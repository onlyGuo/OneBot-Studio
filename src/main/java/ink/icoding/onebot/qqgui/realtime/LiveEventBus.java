package ink.icoding.onebot.qqgui.realtime;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class LiveEventBus {
    private static final Logger log = LoggerFactory.getLogger(LiveEventBus.class);
    private final ConcurrentHashMap<Long, CopyOnWriteArraySet<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private ScheduledExecutorService heartbeatExecutor;

    @PostConstruct
    void startHeartbeat() {
        heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(daemonFactory("onebot-sse-heartbeat-"));
        heartbeatExecutor.scheduleAtFixedRate(() -> {
            long now = System.currentTimeMillis();
            for (Long botId : subscribers.keySet()) emit(botId, "heartbeat", Map.of("timestamp", now));
        }, 20, 20, TimeUnit.SECONDS);
    }

    @PreDestroy
    void shutdown() {
        if (heartbeatExecutor != null) heartbeatExecutor.shutdownNow();
        subscribers.values().forEach(set -> set.forEach(SseEmitter::complete));
        subscribers.clear();
    }

    public SseEmitter subscribe(long botId) {
        SseEmitter emitter = new SseEmitter(0L);
        CopyOnWriteArraySet<SseEmitter> set = subscribers.computeIfAbsent(botId,
                ignored -> new CopyOnWriteArraySet<>());
        set.add(emitter);
        Runnable cleanup = () -> remove(botId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ignored -> cleanup.run());
        send(botId, emitter, new LiveEnvelope("stream.connected", Map.of("botId", botId,
                "timestamp", System.currentTimeMillis())));
        return emitter;
    }

    public void emit(long botId, String type, Object payload) {
        LiveEnvelope envelope = new LiveEnvelope(type, payload);
        Set<SseEmitter> set = subscribers.get(botId);
        if (set == null || set.isEmpty()) return;
        for (SseEmitter emitter : set) send(botId, emitter, envelope);
    }

    private void send(long botId, SseEmitter emitter, LiveEnvelope envelope) {
        try {
            emitter.send(SseEmitter.event().data(envelope, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException exception) {
            remove(botId, emitter);
            try {
                // A browser closing an EventSource commonly surfaces as a
                // broken pipe here. The stream is already unusable, so finish
                // it normally instead of dispatching the disconnect through
                // the JSON API exception handler as a false 500 response.
                emitter.complete();
            } catch (IllegalStateException ignored) {
                log.trace("SSE emitter already completed for bot {}", botId);
            }
        }
    }

    private void remove(long botId, SseEmitter emitter) {
        CopyOnWriteArraySet<SseEmitter> set = subscribers.get(botId);
        if (set == null) return;
        set.remove(emitter);
        if (set.isEmpty()) subscribers.remove(botId, set);
    }

    private ThreadFactory daemonFactory(String prefix) {
        AtomicLong sequence = new AtomicLong();
        return task -> {
            Thread thread = new Thread(task, prefix + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    public record LiveEnvelope(String type, Object payload) {
    }
}
