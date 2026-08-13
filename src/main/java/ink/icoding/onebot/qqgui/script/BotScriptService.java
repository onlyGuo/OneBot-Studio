package ink.icoding.onebot.qqgui.script;

import ink.icoding.onebot.qqgui.api.ApiException;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;

@Service
public final class BotScriptService {

    private static final int MAX_CODE_LENGTH = 1_048_576;
    private static final int MAX_ERROR_LENGTH = 16_000;

    private final BotScriptMapper mapper;
    private final BotConfigMapper botConfigMapper;
    private final ScriptRuntimeManager runtimeManager;
    private final ScriptResources resources;
    private final ScriptLogBuffer logs;
    private final ConcurrentMap<Long, Object> botLocks = new ConcurrentHashMap<>();

    public BotScriptService(
            BotScriptMapper mapper,
            BotConfigMapper botConfigMapper,
            ScriptRuntimeManager runtimeManager,
            ScriptResources resources,
            ScriptLogBuffer logs
    ) {
        this.mapper = mapper;
        this.botConfigMapper = botConfigMapper;
        this.runtimeManager = runtimeManager;
        this.resources = resources;
        this.logs = logs;
    }

    public BotScriptView get(long botId) {
        requireBot(botId);
        synchronized (lock(botId)) {
            BotScriptRecord record = getOrCreate(botId);
            ensureExpectedRuntime(record);
            return view(record);
        }
    }

    public ScriptUpdateResponse update(long botId, ScriptUpdateRequest request) {
        requireBot(botId);
        Objects.requireNonNull(request, "request");
        return save(botId, request.code(), request.enabled(), request.activate() == null || request.activate());
    }

    public ScriptUpdateResponse reload(long botId) {
        requireBot(botId);
        synchronized (lock(botId)) {
            BotScriptRecord record = getOrCreate(botId);
            return activateDraft(record, Boolean.TRUE.equals(record.getEnabled()));
        }
    }

    public ScriptLogPage logs(long botId, long afterSequence, int limit) {
        requireBot(botId);
        return logs.read(botId, Math.max(0, afterSequence), limit);
    }

    public void clearLogs(long botId) {
        requireBot(botId);
        logs.clear(botId);
    }

    /** Called by bot deletion after (or just before) removing the BotConfig row. */
    public void deleteForBot(long botId) {
        validateBotId(botId);
        Object lock = lock(botId);
        synchronized (lock) {
            runtimeManager.stop(botId);
            mapper.deleteById(botId);
            logs.clear(botId);
        }
        botLocks.remove(botId, lock);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void restoreEnabledScripts() {
        List<BotScriptRecord> records = mapper.selectAll();
        for (BotScriptRecord record : records) {
            if (botConfigMapper.selectById(record.getBotId()) == null) {
                continue;
            }
            normalize(record);
            if (Boolean.TRUE.equals(record.getEnabled())) {
                ScriptActivationResult activation = await(runtimeManager.activate(
                        record.getBotId(), record.getActiveCode(), record.getActiveVersion()));
                if (!activation.success()) {
                    record.setLastError(limitError("Startup activation failed: " + activation.error()));
                    record.setUpdatedAt(System.currentTimeMillis());
                    mapper.updateById(record);
                }
            }
        }
    }

    private ScriptUpdateResponse save(long botId, String code, Boolean requestedEnabled, boolean activate) {
        validateBotId(botId);
        validateCode(code);
        synchronized (lock(botId)) {
            BotScriptRecord record = getOrCreate(botId);
            boolean targetEnabled = requestedEnabled == null
                    ? Boolean.TRUE.equals(record.getEnabled())
                    : requestedEnabled;
            record.setDraftCode(code);
            record.setEnabled(targetEnabled);
            record.setUpdatedAt(System.currentTimeMillis());

            if (!activate) {
                record.setLastError(null);
                mapper.updateById(record);
                if (!targetEnabled) {
                    runtimeManager.stop(botId);
                } else {
                    ensureExpectedRuntime(record);
                }
                return new ScriptUpdateResponse(view(record), true, false, null);
            }
            return activateDraft(record, targetEnabled);
        }
    }

    private ScriptUpdateResponse activateDraft(BotScriptRecord record, boolean targetEnabled) {
        String previousCode = record.getActiveCode();
        long previousVersion = record.getActiveVersion();
        long candidateVersion = previousVersion + 1;
        ScriptActivationResult activation = await(runtimeManager.activate(
                record.getBotId(), record.getDraftCode(), candidateVersion));

        if (activation.success()) {
            record.setActiveCode(record.getDraftCode());
            record.setActiveVersion(candidateVersion);
            record.setLastError(null);
            record.setEnabled(targetEnabled);
            record.setUpdatedAt(System.currentTimeMillis());
            record.setActivatedAt(System.currentTimeMillis());
            try {
                mapper.updateById(record);
            } catch (RuntimeException persistenceFailure) {
                restorePreviousRuntime(record.getBotId(), previousCode, previousVersion);
                throw persistenceFailure;
            }
            if (!targetEnabled) {
                runtimeManager.stop(record.getBotId());
            }
            return new ScriptUpdateResponse(view(record), true, true, null);
        }

        String error = limitError(activation.error());
        record.setLastError(error);
        record.setEnabled(targetEnabled);
        record.setUpdatedAt(System.currentTimeMillis());
        mapper.updateById(record);
        if (!targetEnabled) {
            runtimeManager.stop(record.getBotId());
        } else if (!runtimeManager.isRunning(record.getBotId()) && previousCode != null) {
            restorePreviousRuntime(record.getBotId(), previousCode, previousVersion);
        }
        // A bad draft is a normal editor result rather than an HTTP transport error.
        return new ScriptUpdateResponse(view(record), false, false, error);
    }

    private void restorePreviousRuntime(long botId, String previousCode, long previousVersion) {
        if (previousCode == null) {
            runtimeManager.stop(botId);
            return;
        }
        ScriptActivationResult restored = await(runtimeManager.activate(botId, previousCode, previousVersion));
        if (!restored.success()) {
            logs.append(botId, ScriptLogLevel.ERROR,
                    "Could not restore previous script v" + previousVersion + ": " + restored.error());
        }
    }

    private void ensureExpectedRuntime(BotScriptRecord record) {
        if (!Boolean.TRUE.equals(record.getEnabled())) {
            runtimeManager.stop(record.getBotId());
            return;
        }
        if (!runtimeManager.isRunning(record.getBotId())) {
            ScriptActivationResult activation = await(runtimeManager.activate(
                    record.getBotId(), record.getActiveCode(), record.getActiveVersion()));
            if (!activation.success()) {
                record.setLastError(limitError(activation.error()));
                record.setUpdatedAt(System.currentTimeMillis());
                mapper.updateById(record);
            }
        }
    }

    private BotScriptRecord getOrCreate(long botId) {
        validateBotId(botId);
        BotScriptRecord record = mapper.selectById(botId);
        if (record != null) {
            normalize(record);
            return record;
        }
        long now = System.currentTimeMillis();
        record = new BotScriptRecord();
        record.setBotId(botId);
        record.setDraftCode(resources.defaultScript());
        record.setActiveCode(resources.defaultScript());
        record.setEnabled(true);
        record.setActiveVersion(1L);
        record.setLastError(null);
        record.setUpdatedAt(now);
        record.setActivatedAt(now);
        mapper.insertScript(record);
        ScriptActivationResult activation = await(runtimeManager.activate(botId,
                record.getActiveCode(), record.getActiveVersion()));
        if (!activation.success()) {
            record.setLastError(limitError(activation.error()));
            mapper.updateById(record);
        }
        return record;
    }

    private static void normalize(BotScriptRecord record) {
        if (record.getDraftCode() == null) {
            record.setDraftCode("");
        }
        if (record.getActiveCode() == null) {
            record.setActiveCode("");
        }
        if (record.getEnabled() == null) {
            record.setEnabled(false);
        }
        if (record.getActiveVersion() == null) {
            record.setActiveVersion(0L);
        }
        if (record.getUpdatedAt() == null) {
            record.setUpdatedAt(0L);
        }
        if (record.getActivatedAt() == null) {
            record.setActivatedAt(0L);
        }
    }

    private BotScriptView view(BotScriptRecord record) {
        return new BotScriptView(
                record.getBotId(),
                record.getDraftCode(),
                record.getActiveCode(),
                Boolean.TRUE.equals(record.getEnabled()),
                runtimeManager.isRunning(record.getBotId()),
                record.getActiveVersion(),
                record.getLastError(),
                instant(record.getUpdatedAt()),
                instant(record.getActivatedAt()),
                Objects.equals(record.getDraftCode(), record.getActiveCode())
        );
    }

    private static ScriptActivationResult await(
            java.util.concurrent.CompletableFuture<ScriptActivationResult> activation
    ) {
        try {
            return activation.get(45, TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException exception) {
            return ScriptActivationResult.failure(0, "Script activation result timed out");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return ScriptActivationResult.failure(0, "Script activation was interrupted");
        } catch (java.util.concurrent.ExecutionException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            return ScriptActivationResult.failure(0,
                    cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage());
        }
    }

    private Object lock(long botId) {
        validateBotId(botId);
        return botLocks.computeIfAbsent(botId, ignored -> new Object());
    }

    private static void validateBotId(long botId) {
        if (botId <= 0) {
            throw new IllegalArgumentException("botId must be positive");
        }
    }

    private void requireBot(long botId) {
        validateBotId(botId);
        if (botConfigMapper.selectById(botId) == null) {
            throw ApiException.notFound("Bot");
        }
    }

    private static void validateCode(String code) {
        if (code == null) {
            throw new IllegalArgumentException("Script code is required");
        }
        if (code.length() > MAX_CODE_LENGTH) {
            throw new IllegalArgumentException("Script exceeds " + MAX_CODE_LENGTH + " characters");
        }
    }

    private static String limitError(String error) {
        if (error == null) {
            return "Unknown script error";
        }
        return error.length() <= MAX_ERROR_LENGTH
                ? error
                : error.substring(0, MAX_ERROR_LENGTH) + "\u2026";
    }

    private static Instant instant(Long epochMillis) {
        return epochMillis == null || epochMillis <= 0 ? null : Instant.ofEpochMilli(epochMillis);
    }
}
