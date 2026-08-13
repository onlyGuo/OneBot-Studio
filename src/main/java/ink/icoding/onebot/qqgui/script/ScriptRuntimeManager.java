package ink.icoding.onebot.qqgui.script;

import ink.icoding.onebot.qqgui.bot.BotEventEnvelope;
import ink.icoding.onebot.qqgui.bot.BotRuntimeManager;
import ink.icoding.onebot.qqgui.realtime.LiveEventBus;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;

@Component
public final class ScriptRuntimeManager implements AutoCloseable {

    private final BotRuntimeManager botRuntimeManager;
    private final LiveEventBus liveEventBus;
    private final BotConfigMapper botConfigMapper;
    private final ScriptLogBuffer logs;
    private final ScriptResources resources;
    private final Duration actionTimeout;
    private final Duration loadTimeout;
    private final Duration eventTimeout;
    private final int eventQueueCapacity;
    private final ScriptJsonCodec jsonCodec = new ScriptJsonCodec();
    private final ConcurrentMap<Long, BotScriptRuntime> runtimes = new ConcurrentHashMap<>();
    private final ScheduledExecutorService watchdog;

    public ScriptRuntimeManager(
            BotRuntimeManager botRuntimeManager,
            LiveEventBus liveEventBus,
            BotConfigMapper botConfigMapper,
            ScriptLogBuffer logs,
            ScriptResources resources,
            @Value("${onebot.script.action-timeout:15s}") Duration actionTimeout,
            @Value("${onebot.script.load-timeout:10s}") Duration loadTimeout,
            @Value("${onebot.script.event-timeout:5m}") Duration eventTimeout,
            @Value("${onebot.script.event-queue-capacity:2048}") int eventQueueCapacity
    ) {
        this.botRuntimeManager = botRuntimeManager;
        this.liveEventBus = liveEventBus;
        this.botConfigMapper = botConfigMapper;
        this.logs = logs;
        this.resources = resources;
        this.actionTimeout = positive(actionTimeout, Duration.ofSeconds(15));
        this.loadTimeout = positive(loadTimeout, Duration.ofSeconds(10));
        this.eventTimeout = positive(eventTimeout, Duration.ofMinutes(5));
        this.eventQueueCapacity = Math.max(64, eventQueueCapacity);
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "onebot-script-watchdog");
            thread.setDaemon(true);
            return thread;
        };
        this.watchdog = Executors.newScheduledThreadPool(2, factory);
    }

    public CompletableFuture<ScriptActivationResult> activate(long botId, String code, long version) {
        BotScriptRuntime runtime = runtimes.computeIfAbsent(botId, this::newRuntime);
        return runtime.activate(code, version);
    }

    public void stop(long botId) {
        BotScriptRuntime runtime = runtimes.remove(botId);
        if (runtime != null) {
            runtime.close();
            logs.append(botId, ScriptLogLevel.INFO, "Script stopped");
        }
    }

    public boolean isRunning(long botId) {
        BotScriptRuntime runtime = runtimes.get(botId);
        return runtime != null && runtime.isRunning();
    }

    @EventListener
    public void onBotEvent(BotEventEnvelope envelope) {
        BotScriptRuntime runtime = runtimes.get(envelope.botId());
        if (runtime == null || !runtime.isRunning()) {
            return;
        }
        try {
            Map<String, Object> event = envelope.rawEvent() == null ? Map.of() : envelope.rawEvent();
            runtime.dispatch(jsonCodec.write(event));
        } catch (RuntimeException exception) {
            logs.append(envelope.botId(), ScriptLogLevel.ERROR,
                    "Could not serialize bot event for script: " + exception.getMessage());
        }
    }

    private BotScriptRuntime newRuntime(long botId) {
        return new BotScriptRuntime(
                botId,
                botRuntimeManager,
                liveEventBus,
                botConfigMapper,
                logs,
                resources,
                watchdog,
                actionTimeout,
                loadTimeout,
                eventTimeout,
                eventQueueCapacity
        );
    }

    private static Duration positive(Duration value, Duration fallback) {
        return value == null || value.isZero() || value.isNegative() ? fallback : value;
    }

    @Override
    @PreDestroy
    public void close() {
        for (BotScriptRuntime runtime : new ArrayList<>(runtimes.values())) {
            runtime.close();
        }
        runtimes.clear();
        watchdog.shutdownNow();
    }
}
