package ink.icoding.onebot.qqgui.script;

import ink.icoding.onebot.qqgui.bot.BotRuntimeManager;
import ink.icoding.onebot.qqgui.realtime.LiveEventBus;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;

import java.time.Duration;
import java.util.concurrent.BlockingDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** A context-confined, single-threaded runtime for exactly one bot. */
final class BotScriptRuntime implements AutoCloseable {

    private final long botId;
    private final BotRuntimeManager botRuntimeManager;
    private final LiveEventBus liveEventBus;
    private final BotConfigMapper botConfigMapper;
    private final ScriptLogBuffer logs;
    private final ScriptResources resources;
    private final ScheduledExecutorService watchdog;
    private final Duration actionTimeout;
    private final Duration loadTimeout;
    private final Duration eventTimeout;
    private final BlockingDeque<Runnable> taskQueue;
    private final ThreadPoolExecutor executor;
    private final AtomicReference<ScriptJsContext> executingContext = new AtomicReference<>();

    private volatile ScriptJsContext context;
    private volatile ScriptJsContext.ScriptJsFunction dispatch;
    private volatile String activeCode;
    private volatile long activeVersion;
    private volatile boolean closed;

    BotScriptRuntime(
            long botId,
            BotRuntimeManager botRuntimeManager,
            LiveEventBus liveEventBus,
            BotConfigMapper botConfigMapper,
            ScriptLogBuffer logs,
            ScriptResources resources,
            ScheduledExecutorService watchdog,
            Duration actionTimeout,
            Duration loadTimeout,
            Duration eventTimeout,
            int eventQueueCapacity
    ) {
        this.botId = botId;
        this.botRuntimeManager = botRuntimeManager;
        this.liveEventBus = liveEventBus;
        this.botConfigMapper = botConfigMapper;
        this.logs = logs;
        this.resources = resources;
        this.watchdog = watchdog;
        this.actionTimeout = actionTimeout;
        this.loadTimeout = loadTimeout;
        this.eventTimeout = eventTimeout;
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "onebot-script-" + botId);
            thread.setDaemon(true);
            return thread;
        };
        this.taskQueue = new LinkedBlockingDeque<>(Math.max(64, eventQueueCapacity));
        this.executor = new ThreadPoolExecutor(
                1,
                1,
                0,
                TimeUnit.MILLISECONDS,
                taskQueue,
                factory,
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    CompletableFuture<ScriptActivationResult> activate(String code, long version) {
        CompletableFuture<ScriptActivationResult> result = new CompletableFuture<>();
        if (closed) {
            return CompletableFuture.completedFuture(
                    ScriptActivationResult.failure(version, "Script runtime is closed"));
        }
        try {
            // Control operations jump ahead of queued events. This keeps a save
            // request bounded by the current handler + load timeout and avoids a
            // late activation after the HTTP request has already timed out.
            executor.prestartCoreThread();
            Runnable control = () -> activateOnScriptThread(code, version, result);
            boolean accepted = !executor.isShutdown() && taskQueue.offerFirst(control);
            if (!accepted && !executor.isShutdown() && taskQueue.pollLast() != null) {
                accepted = taskQueue.offerFirst(control);
                if (accepted) {
                    logs.append(botId, ScriptLogLevel.WARN,
                            "Dropped one queued event to prioritize script reload");
                }
            }
            if (!accepted) {
                throw new RejectedExecutionException("Script control queue is full");
            }
        } catch (RejectedExecutionException exception) {
            result.complete(ScriptActivationResult.failure(version, "Script event queue is full"));
        }
        return result;
    }

    void dispatch(String eventJson) {
        if (closed || context == null || dispatch == null) {
            return;
        }
        try {
            executor.execute(() -> dispatchOnScriptThread(eventJson));
        } catch (RejectedExecutionException exception) {
            logs.append(botId, ScriptLogLevel.WARN,
                    "Script event queue is full; newest event was dropped");
        }
    }

    boolean isRunning() {
        return !closed && context != null && dispatch != null;
    }

    private void activateOnScriptThread(
            String code,
            long version,
            CompletableFuture<ScriptActivationResult> result
    ) {
        AtomicReference<ScriptJsContext> candidateRef = new AtomicReference<>();
        AtomicBoolean timedOut = new AtomicBoolean();
        ScheduledFuture<?> timeout = watchdog.schedule(() -> {
            timedOut.set(true);
            ScriptJsContext candidate = candidateRef.get();
            closeContext(candidate, true);
            result.complete(ScriptActivationResult.failure(version,
                    "Script activation exceeded " + loadTimeout));
        }, loadTimeout.toMillis(), TimeUnit.MILLISECONDS);

        ScriptJsContext candidate = null;
        try {
            candidate = createContext();
            candidateRef.set(candidate);
            executingContext.set(candidate);
            if (timedOut.get()) {
                throw new IllegalStateException("Script activation timed out");
            }
            candidate.eval(resources.bootstrap(), "onebot-bootstrap.js", true);
            candidate.eval(code, "bot-" + botId + ".js", false);
            ScriptJsContext.ScriptJsFunction candidateDispatch = candidate.binding("__onebotDispatch");
            if (candidateDispatch == null || !candidateDispatch.canExecute()) {
                throw new IllegalStateException("Script bootstrap did not expose an event dispatcher");
            }
            if (timedOut.get() || closed) {
                throw new IllegalStateException(closed
                        ? "Script runtime was stopped during activation"
                        : "Script activation timed out");
            }

            ScriptJsContext previous = context;
            context = candidate;
            dispatch = candidateDispatch;
            activeCode = code;
            activeVersion = version;
            executingContext.compareAndSet(candidate, null);
            candidateRef.set(null);
            candidate = null;
            closeContext(previous, false);
            logs.append(botId, ScriptLogLevel.INFO, "Script v" + version + " activated");
            result.complete(ScriptActivationResult.success(version));
        } catch (Throwable error) {
            String message = describe(error);
            if (!timedOut.get()) {
                logs.append(botId, ScriptLogLevel.ERROR, "Script activation failed: " + message);
                result.complete(ScriptActivationResult.failure(version, message));
            }
        } finally {
            timeout.cancel(false);
            candidateRef.set(null);
            executingContext.compareAndSet(candidate, null);
            closeContext(candidate, true);
        }
    }

    private void dispatchOnScriptThread(String eventJson) {
        ScriptJsContext current = context;
        ScriptJsContext.ScriptJsFunction currentDispatch = dispatch;
        if (closed || current == null || currentDispatch == null) {
            return;
        }
        AtomicBoolean timedOut = new AtomicBoolean();
        ScheduledFuture<?> timeout = watchdog.schedule(() -> {
            timedOut.set(true);
            closeContext(current, true);
        }, eventTimeout.toMillis(), TimeUnit.MILLISECONDS);
        try {
            executingContext.set(current);
            currentDispatch.executeVoid(eventJson);
        } catch (Throwable error) {
            if (timedOut.get()) {
                logs.append(botId, ScriptLogLevel.ERROR,
                        "Event handler exceeded " + eventTimeout + "; context was restarted");
            } else {
                logs.append(botId, ScriptLogLevel.ERROR,
                        "Uncaught script dispatch error: " + describe(error));
            }
        } finally {
            timeout.cancel(false);
            executingContext.compareAndSet(current, null);
        }

        if (timedOut.get() && context == current) {
            context = null;
            dispatch = null;
            recoverAfterTimeout();
        }
    }

    private void recoverAfterTimeout() {
        if (closed || activeCode == null) {
            return;
        }
        CompletableFuture<ScriptActivationResult> ignored = new CompletableFuture<>();
        activateOnScriptThread(activeCode, activeVersion, ignored);
        ScriptActivationResult outcome = ignored.getNow(null);
        if (outcome != null && !outcome.success()) {
            logs.append(botId, ScriptLogLevel.ERROR,
                    "Script context recovery failed: " + outcome.error());
        }
    }

    private ScriptJsContext createContext() {
        return ScriptJsContexts.create(
                new BotScriptBridge(botId, botRuntimeManager, liveEventBus, logs, actionTimeout),
                new ScriptConsoleBridge(botId, logs),
                new ScriptHttpBridge(),
                new ScriptLlmBridge(botId, botConfigMapper, eventTimeout));
    }

    private static String describe(Throwable error) {
        Throwable detail = error;
        while (detail.getCause() != null && detail.getCause() != detail) {
            detail = detail.getCause();
        }
        String message = detail.getMessage();
        return limit(message == null || message.isBlank()
                ? detail.getClass().getSimpleName()
                : message);
    }

    private static String limit(String message) {
        return message.length() <= 16_000 ? message : message.substring(0, 16_000) + "\u2026";
    }

    private static void closeContext(ScriptJsContext target, boolean cancelIfExecuting) {
        if (target == null) {
            return;
        }
        try {
            target.close(cancelIfExecuting);
        } catch (IllegalStateException ignored) {
            // Already closed, or another watchdog is currently cancelling it.
        }
    }

    @Override
    public void close() {
        closed = true;
        executor.getQueue().clear();
        executor.shutdownNow();
        ScriptJsContext current = context;
        ScriptJsContext executing = executingContext.getAndSet(null);
        context = null;
        dispatch = null;
        closeContext(current, true);
        if (executing != current) {
            closeContext(executing, true);
        }
        try {
            if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                logs.append(botId, ScriptLogLevel.WARN, "Script thread did not stop within 2 seconds");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
