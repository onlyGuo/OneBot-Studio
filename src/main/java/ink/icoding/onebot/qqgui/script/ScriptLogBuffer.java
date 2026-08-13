package ink.icoding.onebot.qqgui.script;

import ink.icoding.onebot.qqgui.realtime.LiveEventBus;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Per-bot bounded logs. Entries are also mirrored to the normal live-event bus. */
@Component
public final class ScriptLogBuffer {

    private final int capacity;
    private final Clock clock;
    private final LiveEventBus liveEventBus;
    private final ConcurrentMap<Long, BotLog> logs = new ConcurrentHashMap<>();

    @Autowired
    public ScriptLogBuffer(
            LiveEventBus liveEventBus,
            @Value("${onebot.script.log-capacity:5000}") int capacity
    ) {
        this(capacity, Clock.systemUTC(), liveEventBus);
    }

    ScriptLogBuffer(int capacity, Clock clock, LiveEventBus liveEventBus) {
        this.capacity = Math.max(100, capacity);
        this.clock = clock;
        this.liveEventBus = liveEventBus;
    }

    public ScriptLogEntry append(long botId, ScriptLogLevel level, String message) {
        BotLog botLog = logs.computeIfAbsent(botId, ignored -> new BotLog());
        ScriptLogEntry entry;
        synchronized (botLog) {
            long sequence = botLog.sequence.incrementAndGet();
            entry = new ScriptLogEntry(sequence, Instant.now(clock), level, limit(message, 32_768));
            botLog.entries.addLast(entry);
            while (botLog.entries.size() > capacity) {
                botLog.entries.removeFirst();
            }
        }
        if (liveEventBus != null) {
            liveEventBus.emit(botId, "script.log", entry);
        }
        return entry;
    }

    public ScriptLogPage read(long botId, long afterSequence, int requestedLimit) {
        int limit = Math.max(1, Math.min(requestedLimit, 2_000));
        BotLog botLog = logs.get(botId);
        if (botLog == null) {
            return new ScriptLogPage(List.of(), Math.max(0, afterSequence), false);
        }
        synchronized (botLog) {
            long first = botLog.entries.isEmpty()
                    ? botLog.sequence.get() + 1
                    : botLog.entries.getFirst().sequence();
            boolean truncated = afterSequence > 0 && afterSequence < first - 1;
            List<ScriptLogEntry> result = new ArrayList<>(Math.min(limit, botLog.entries.size()));
            for (ScriptLogEntry entry : botLog.entries) {
                if (entry.sequence() > afterSequence) {
                    result.add(entry);
                    if (result.size() == limit) {
                        break;
                    }
                }
            }
            long next = result.isEmpty()
                    ? Math.max(afterSequence, first - 1)
                    : result.get(result.size() - 1).sequence();
            return new ScriptLogPage(List.copyOf(result), next, truncated);
        }
    }

    public void clear(long botId) {
        logs.remove(botId);
    }

    private static String limit(String message, int max) {
        String safe = message == null ? "null" : message;
        return safe.length() <= max ? safe : safe.substring(0, max) + "\u2026 [truncated]";
    }

    private static final class BotLog {
        private final AtomicLong sequence = new AtomicLong();
        private final Deque<ScriptLogEntry> entries = new ArrayDeque<>();
    }
}
