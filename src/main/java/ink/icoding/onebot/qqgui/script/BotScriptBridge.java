package ink.icoding.onebot.qqgui.script;

import com.fasterxml.jackson.databind.JsonNode;
import ink.icoding.onebot.qqgui.bot.BotRuntimeManager;
import ink.icoding.onebot.qqgui.realtime.LiveEventBus;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/** The only bot capability exposed to guest JavaScript. */
public final class BotScriptBridge {

    private static final Pattern ACTION = Pattern.compile("[A-Za-z0-9_.-]{1,160}");

    private final long botId;
    private final BotRuntimeManager botRuntimeManager;
    private final LiveEventBus liveEventBus;
    private final ScriptLogBuffer logs;
    private final Duration actionTimeout;

    BotScriptBridge(
            long botId,
            BotRuntimeManager botRuntimeManager,
            LiveEventBus liveEventBus,
            ScriptLogBuffer logs,
            Duration actionTimeout
    ) {
        this.botId = botId;
        this.botRuntimeManager = botRuntimeManager;
        this.liveEventBus = liveEventBus;
        this.logs = logs;
        this.actionTimeout = actionTimeout;
    }

    public Object call(String action, Object params) {
        String safeAction = Objects.requireNonNull(action, "action").trim();
        if (!ACTION.matcher(safeAction).matches()) {
            throw new IllegalArgumentException("Invalid OneBot action name");
        }
        Object safeParams = params == null ? Map.of() : ScriptValueConverter.fromGuest(params);
        try {
            JsonNode result = botRuntimeManager.requireClient(botId)
                    .call(safeAction, safeParams)
                    .get(actionTimeout.toMillis(), TimeUnit.MILLISECONDS);
            return ScriptValueConverter.toPlainJava(result);
        } catch (TimeoutException exception) {
            String message = "OneBot action timed out: " + safeAction;
            logs.append(botId, ScriptLogLevel.ERROR, message);
            throw new ScriptActionException(message, exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ScriptActionException("OneBot action interrupted: " + safeAction, exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            String message = "OneBot action failed (" + safeAction + "): " + safeMessage(cause);
            logs.append(botId, ScriptLogLevel.ERROR, message);
            throw new ScriptActionException(message, cause);
        } catch (RuntimeException exception) {
            String message = "OneBot action unavailable (" + safeAction + "): " + safeMessage(exception);
            logs.append(botId, ScriptLogLevel.ERROR, message);
            throw new ScriptActionException(message, exception);
        }
    }

    public void emit(String type, Object payload) {
        if (type == null || type.isBlank() || type.length() > 128) {
            throw new IllegalArgumentException("Live event type must be 1-128 characters");
        }
        liveEventBus.emit(botId, type, ScriptValueConverter.fromGuest(payload));
    }

    public long botId() {
        return botId;
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    static final class ScriptActionException extends RuntimeException {
        ScriptActionException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
