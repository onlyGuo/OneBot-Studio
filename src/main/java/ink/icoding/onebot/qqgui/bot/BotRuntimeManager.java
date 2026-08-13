package ink.icoding.onebot.qqgui.bot;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import ink.icoding.onebot4j.ConnectionState;
import ink.icoding.onebot4j.OneBotClient;
import ink.icoding.onebot4j.OneBotConfig;
import ink.icoding.onebot4j.event.OneBotEvent;
import ink.icoding.onebot4j.event.OneBotEventListener;
import ink.icoding.onebot4j.model.LoginInfo;
import ink.icoding.onebot.qqgui.api.ApiException;
import ink.icoding.onebot.qqgui.persistence.entity.BotConfig;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;
import ink.icoding.onebot.qqgui.realtime.LiveEventBus;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class BotRuntimeManager {
    private static final Logger log = LoggerFactory.getLogger(BotRuntimeManager.class);
    private final BotConfigMapper botMapper;
    private final BotEventPersistenceService eventPersistence;
    private final LiveEventBus liveEventBus;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper json = new ObjectMapper();
    private final ConcurrentHashMap<Long, RuntimeHandle> clients = new ConcurrentHashMap<>();
    private ScheduledExecutorService stateMonitor;

    public BotRuntimeManager(BotConfigMapper botMapper, BotEventPersistenceService eventPersistence,
                             LiveEventBus liveEventBus, ApplicationEventPublisher eventPublisher) {
        this.botMapper = botMapper;
        this.eventPersistence = eventPersistence;
        this.liveEventBus = liveEventBus;
        this.eventPublisher = eventPublisher;
    }

    @PostConstruct
    void startStateMonitor() {
        AtomicLong sequence = new AtomicLong();
        stateMonitor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "onebot-state-monitor-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        stateMonitor.scheduleAtFixedRate(this::publishStateTransitions, 1, 1, TimeUnit.SECONDS);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void connectConfiguredBots() {
        for (BotConfig bot : botMapper.selectAll()) {
            if (Boolean.TRUE.equals(bot.getAutoConnect())) {
                connectInternal(bot, false).exceptionally(error -> {
                    log.warn("Initial connection to bot {} failed: {}", bot.getId(), rootMessage(error));
                    return null;
                });
            }
        }
    }

    public OneBotClient requireClient(long botId) {
        RuntimeHandle handle = clients.get(botId);
        if (handle == null || !handle.client.isConnected()) {
            if (botMapper.selectById(botId) == null) throw ApiException.notFound("Bot");
            throw new ApiException(HttpStatus.CONFLICT, "BOT_OFFLINE", "Bot 当前未连接");
        }
        return handle.client;
    }

    public CompletableFuture<LoginInfo> connect(long botId) {
        BotConfig bot = requireBot(botId);
        botMapper.updateAutoConnect(botId, true, System.currentTimeMillis());
        return connectInternal(bot, true);
    }

    public void disconnect(long botId) {
        requireBot(botId);
        botMapper.updateAutoConnect(botId, false, System.currentTimeMillis());
        stopRuntime(botId, "manual disconnect");
    }

    public CompletableFuture<LoginInfo> reconnect(long botId) {
        BotConfig bot = requireBot(botId);
        botMapper.updateAutoConnect(botId, true, System.currentTimeMillis());
        stopRuntime(botId, "manual reconnect");
        return connectInternal(bot, true);
    }

    public void configurationChanged(long botId, boolean connect) {
        stopRuntime(botId, "configuration changed");
        if (connect) {
            BotConfig bot = requireBot(botId);
            connectInternal(bot, false).exceptionally(error -> {
                log.warn("Connection after updating bot {} failed: {}", botId, rootMessage(error));
                return null;
            });
        }
    }

    public CompletableFuture<LoginInfo> testConnection(String wsUrl, String accessToken) {
        OneBotClient testClient = createClient(null, wsUrl, accessToken, false);
        return testClient.login().orTimeout(20, TimeUnit.SECONDS)
                .whenComplete((ignored, error) -> testClient.close());
    }

    public RuntimeStatus status(long botId) {
        RuntimeHandle handle = clients.get(botId);
        if (handle == null) return new RuntimeStatus(ConnectionState.DISCONNECTED.name(), false, null);
        boolean online = handle.client.isConnected();
        return new RuntimeStatus(handle.client.state().name(), online, online ? null : handle.lastError);
    }

    public void stopRuntime(long botId, String reason) {
        RuntimeHandle handle = clients.remove(botId);
        if (handle != null) {
            handle.client.close();
            liveEventBus.emit(botId, "status", statusPayload(ConnectionState.DISCONNECTED, false, null, reason));
        }
    }

    @PreDestroy
    public void shutdown() {
        if (stateMonitor != null) stateMonitor.shutdownNow();
        clients.forEach((id, handle) -> handle.client.close());
        clients.clear();
    }

    private CompletableFuture<LoginInfo> connectInternal(BotConfig bot, boolean requested) {
        RuntimeHandle handle = clients.compute(bot.getId(), (id, current) -> {
            if (current != null && current.client.state() != ConnectionState.CLOSED
                    && current.fingerprint.equals(fingerprint(bot))) return current;
            if (current != null) current.client.close();
            return new RuntimeHandle(createClient(bot.getId(), bot.getWsUrl(), bot.getAccessToken(), true),
                    fingerprint(bot));
        });
        liveEventBus.emit(bot.getId(), "status", statusPayload(ConnectionState.CONNECTING, false, null,
                requested ? "connect requested" : "automatic connection"));
        return handle.client.login().thenApply(info -> {
            long now = System.currentTimeMillis();
            handle.lastError = null;
            handle.reportedState = ConnectionState.CONNECTED;
            botMapper.updateRuntimeIdentity(bot.getId(), info.userId(), info.nickname(), now, now);
            liveEventBus.emit(bot.getId(), "status",
                    statusPayload(ConnectionState.CONNECTED, true, null, "connected"));
            return info;
        }).whenComplete((ignored, error) -> {
            if (error == null) return;
            handle.lastError = rootMessage(error);
            liveEventBus.emit(bot.getId(), "status",
                    statusPayload(handle.client.state(), handle.client.isConnected(), handle.lastError,
                            "connection failed"));
        });
    }

    private OneBotClient createClient(Long botId, String wsUrl, String accessToken, boolean autoReconnect) {
        OneBotConfig config = OneBotConfig.builder(wsUrl)
                .accessToken(accessToken == null || accessToken.isBlank() ? null : accessToken)
                .connectTimeout(Duration.ofSeconds(10))
                .actionTimeout(Duration.ofSeconds(20))
                .autoReconnect(autoReconnect)
                .reconnectDelay(Duration.ofSeconds(3))
                .build();
        OneBotClient client = new OneBotClient(config, json, null);
        if (botId != null) client.addListener(listener(botId));
        return client;
    }

    private OneBotEventListener listener(long botId) {
        return new OneBotEventListener() {
            @Override
            public void onEvent(OneBotEvent event) {
                Map<String, Object> raw = json.convertValue(event.raw(), new TypeReference<>() { });
                try {
                    eventPersistence.persistEvent(botId, raw);
                } catch (RuntimeException persistenceError) {
                    log.error("Could not persist event for bot {}", botId, persistenceError);
                    liveEventBus.emit(botId, "error", Map.of("source", "persistence",
                            "message", rootMessage(persistenceError), "timestamp", System.currentTimeMillis()));
                }
                String type = eventType(raw);
                liveEventBus.emit(botId, type, raw);
                eventPublisher.publishEvent(new BotEventEnvelope(botId, raw));
            }

            @Override
            public void onError(Throwable error) {
                RuntimeHandle handle = clients.get(botId);
                String message = rootMessage(error);
                if (handle != null) handle.lastError = message;
                liveEventBus.emit(botId, "error", Map.of("source", "onebot", "message", message,
                        "timestamp", System.currentTimeMillis()));
                ConnectionState state = handle == null ? ConnectionState.DISCONNECTED : handle.client.state();
                liveEventBus.emit(botId, "status", statusPayload(state,
                        handle != null && handle.client.isConnected(), message, "onebot client error"));
            }
        };
    }

    private void publishStateTransitions() {
        try {
            clients.forEach((botId, handle) -> {
                ConnectionState state = handle.client.state();
                synchronized (handle) {
                    if (state == handle.reportedState) return;
                    handle.reportedState = state;
                }
                boolean online = state == ConnectionState.CONNECTED;
                if (online) {
                    handle.lastError = null;
                    handle.client.getLoginInfo().thenAccept(info -> {
                        long now = System.currentTimeMillis();
                        botMapper.updateRuntimeIdentity(botId, info.userId(), info.nickname(), now, now);
                    }).exceptionally(error -> {
                        handle.lastError = rootMessage(error);
                        return null;
                    });
                }
                liveEventBus.emit(botId, "status", statusPayload(state, online,
                        online ? null : handle.lastError, online ? "connection restored" : "state changed"));
            });
        } catch (RuntimeException error) {
            log.warn("Could not poll OneBot runtime states", error);
        }
    }

    private BotConfig requireBot(long botId) {
        BotConfig bot = botMapper.selectById(botId);
        if (bot == null) throw ApiException.notFound("Bot");
        return bot;
    }

    private String fingerprint(BotConfig bot) {
        return bot.getWsUrl() + "\u0000" + (bot.getAccessToken() == null ? "" : bot.getAccessToken());
    }

    private String eventType(Map<String, Object> raw) {
        String postType = String.valueOf(raw.getOrDefault("post_type", "event"));
        Object detail = switch (postType) {
            case "message", "message_sent" -> raw.get("message_type");
            case "notice" -> raw.get("notice_type");
            case "request" -> raw.get("request_type");
            case "meta_event" -> raw.get("meta_event_type");
            default -> null;
        };
        return detail == null ? postType : postType + "." + detail;
    }

    private Map<String, Object> statusPayload(ConnectionState state, boolean online, String error, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("state", state.name());
        payload.put("online", online);
        payload.put("error", error);
        payload.put("reason", reason);
        payload.put("timestamp", System.currentTimeMillis());
        return payload;
    }

    private String rootMessage(Throwable error) {
        Throwable value = error;
        while (value.getCause() != null) value = value.getCause();
        return value.getMessage() == null ? value.getClass().getSimpleName() : value.getMessage();
    }

    private static final class RuntimeHandle {
        private final OneBotClient client;
        private final String fingerprint;
        private volatile String lastError;
        private volatile ConnectionState reportedState = ConnectionState.DISCONNECTED;

        private RuntimeHandle(OneBotClient client, String fingerprint) {
            this.client = client;
            this.fingerprint = fingerprint;
        }
    }

    public record RuntimeStatus(String state, boolean online, String lastError) {
    }
}
