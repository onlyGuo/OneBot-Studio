package ink.icoding.onebot.qqgui.script;

import ink.icoding.llm.agent.AgentClient;
import ink.icoding.llm.agent.AgentClientSession;
import ink.icoding.llm.agent.AgentSessionResult;
import ink.icoding.llm.core.entity.Message;
import ink.icoding.llm.core.entity.ModelType;
import ink.icoding.llm.core.model.LLMModel;
import ink.icoding.llm.core.model.LLMResult;
import ink.icoding.onebot.qqgui.persistence.entity.BotConfig;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Safe Agent4j facade: configured model access without Agent4j's host tools. */
public final class ScriptLlmBridge implements AutoCloseable {
    private final long botId;
    private final BotConfigMapper bots;
    private final Duration timeout;
    private final ExecutorService executor;
    private final Map<String, AgentClientSession> sessions = new ConcurrentHashMap<>();

    ScriptLlmBridge(long botId, BotConfigMapper bots, Duration timeout) {
        this.botId = botId;
        this.bots = bots;
        this.timeout = timeout == null ? Duration.ofMinutes(5) : timeout;
        this.executor = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "onebot-llm-" + botId);
            thread.setDaemon(true);
            return thread;
        });
    }

    public Object config() {
        BotConfig config = requireConfig();
        return Map.of(
                "configured", true,
                "type", config.getLlmType(),
                "baseUrl", config.getLlmBaseUrl(),
                "model", config.getLlmModel(),
                "thinkingEnabled", config.getLlmThinkingEnabled() == null ? "default" : config.getLlmThinkingEnabled()
        );
    }

    public String ask(String prompt) {
        if (prompt == null || prompt.isBlank()) throw new IllegalArgumentException("LLM prompt cannot be empty");
        BotConfig config = requireConfig();
        return await(() -> {
            LLMResult result = model(config).ask(Message.fromUser(prompt));
            result.execute();
            return result.get();
        });
    }

    public String createSession(Object options) {
        BotConfig config = requireConfig();
        AgentClient agent = new AgentClient();
        agent.setModel(model(config));
        agent.clearAllSkills();
        if (options instanceof Map<?, ?> values) {
            Object name = values.get("name");
            Object description = values.get("description");
            if (name != null) agent.setName(String.valueOf(name));
            if (description != null) agent.setDescription(String.valueOf(description));
        }
        String id = UUID.randomUUID().toString();
        sessions.put(id, agent.createSession());
        return id;
    }

    public String chat(String sessionId, String prompt) {
        if (prompt == null || prompt.isBlank()) throw new IllegalArgumentException("LLM prompt cannot be empty");
        AgentClientSession session = sessions.get(sessionId);
        if (session == null) throw new IllegalArgumentException("Unknown LLM session");
        return await(() -> {
            AgentSessionResult result = session.command(prompt);
            result.execute();
            return result.get();
        });
    }

    public boolean closeSession(String sessionId) {
        return sessionId != null && sessions.remove(sessionId) != null;
    }

    private LLMModel model(BotConfig config) {
        ModelType type;
        try {
            type = ModelType.valueOf(config.getLlmType());
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Unsupported LLM type: " + config.getLlmType(), exception);
        }
        return LLMModel.create(type, config.getLlmBaseUrl(), config.getLlmModel(),
                config.getLlmApiKey() == null ? "" : config.getLlmApiKey(), false,
                config.getLlmThinkingEnabled());
    }

    private BotConfig requireConfig() {
        BotConfig config = bots == null ? null : bots.selectById(botId);
        if (config == null || config.getLlmType() == null || config.getLlmBaseUrl() == null
                || config.getLlmModel() == null) {
            throw new IllegalStateException("LLM is not configured for this bot");
        }
        return config;
    }

    private <T> T await(CheckedSupplier<T> supplier) {
        Future<T> future = executor.submit(() -> supplier.get());
        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            future.cancel(true);
            throw new IllegalStateException("LLM request timed out after " + timeout, exception);
        } catch (InterruptedException exception) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LLM request interrupted", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException(cause.getMessage() == null ? "LLM request failed" : cause.getMessage(), cause);
        }
    }

    @Override
    public void close() {
        sessions.clear();
        executor.shutdownNow();
    }

    @FunctionalInterface
    private interface CheckedSupplier<T> { T get() throws Exception; }
}
