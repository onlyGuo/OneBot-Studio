package ink.icoding.onebot.qqgui.script;

import ink.icoding.onebot.qqgui.realtime.LiveEventBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotScriptRuntimeTest {

    private ScheduledExecutorService watchdog;
    private ScriptLogBuffer logs;
    private BotScriptRuntime runtime;
    private RecordingLiveEventBus liveEventBus;

    @BeforeEach
    void setUp() {
        logs = new ScriptLogBuffer(200, Clock.systemUTC(), null);
        watchdog = Executors.newScheduledThreadPool(2);
        liveEventBus = new RecordingLiveEventBus();
        runtime = new BotScriptRuntime(
                7L,
                null,
                liveEventBus,
                logs,
                new ScriptResources(),
                watchdog,
                Duration.ofMillis(500),
                Duration.ofSeconds(3),
                Duration.ofSeconds(3),
                128
        );
    }

    @AfterEach
    void tearDown() {
        if (runtime != null) runtime.close();
        if (watchdog != null) watchdog.shutdownNow();
    }

    @Test
    void failedCandidateKeepsLastKnownGoodContext() throws Exception {
        ScriptActivationResult first = runtime.activate(
                "onMessage(() => console.log('last-known-good'));", 1).get(5, TimeUnit.SECONDS);
        assertTrue(first.success(), first.error());

        ScriptActivationResult failed = runtime.activate(
                "throw new Error('candidate failed');", 2).get(5, TimeUnit.SECONDS);
        assertFalse(failed.success());

        runtime.dispatch("{\"post_type\":\"message\",\"message_type\":\"private\"}");
        assertTrue(awaitLog("last-known-good"));
    }

    @Test
    void hostClassesAreUnavailableAndOldContextSurvives() throws Exception {
        ScriptActivationResult initial = runtime.activate(
                "onEvent(() => console.info('sandbox-ok'));", 1).get(5, TimeUnit.SECONDS);
        assertTrue(initial.success(), initial.error());

        ScriptActivationResult forbidden = runtime.activate(
                "Java.type('java.lang.System').exit(0);", 2).get(5, TimeUnit.SECONDS);
        assertFalse(forbidden.success());

        runtime.dispatch("{\"post_type\":\"notice\",\"notice_type\":\"test\"}");
        assertTrue(awaitLog("sandbox-ok"));
    }

    @Test
    void dispatchesSpecificGenericAndAsyncErrorHandlers() throws Exception {
        String code = """
                on('message.private', () => console.info('alias-private'));
                onMessage(() => console.info('message'));
                onPrivateMessage(() => console.info('private'));
                onEvent(() => console.info('every-event'));
                onMessage(async () => { throw new Error('async-boom'); });
                onError(({ error }) => console.warn('caught-' + error.message));
                """;
        ScriptActivationResult initial = runtime.activate(code, 1).get(5, TimeUnit.SECONDS);
        assertTrue(initial.success(), initial.error());

        runtime.dispatch("{\"post_type\":\"message\",\"message_type\":\"private\",\"user_id\":42}");
        assertTrue(awaitLog("alias-private"));
        assertTrue(awaitLog("message"));
        assertTrue(awaitLog("private"));
        assertTrue(awaitLog("every-event"));
        assertTrue(awaitLog("caught-async-boom"));
    }

    @Test
    void convertsGuestPayloadBeforeCallingTheHostBridge() throws Exception {
        ScriptActivationResult initial = runtime.activate("""
                onMessage((event) => bot.emit('script.probe', {
                  sender: event.user_id,
                  nested: [1, true, 'ok']
                }));
                """, 1).get(5, TimeUnit.SECONDS);
        assertTrue(initial.success(), initial.error());

        runtime.dispatch("{\"post_type\":\"message\",\"message_type\":\"private\",\"user_id\":42}");

        assertTrue(awaitEmission("script.probe", payload -> {
            if (!(payload instanceof Map<?, ?> map)) return false;
            return map.get("sender") instanceof Number sender && sender.longValue() == 42L
                    && List.of(1, true, "ok").equals(map.get("nested"));
        }), () -> "emission=" + liveEventBus.last.get()
                + ", logs=" + logs.read(7L, 0, 2_000).items());
    }

    private boolean awaitLog(String fragment) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (System.nanoTime() < deadline) {
            List<ScriptLogEntry> entries = logs.read(7L, 0, 2_000).items();
            if (entries.stream().anyMatch(entry -> entry.message().contains(fragment))) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    private boolean awaitEmission(String type, java.util.function.Predicate<Object> payloadCheck)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (System.nanoTime() < deadline) {
            Emission emission = liveEventBus.last.get();
            if (emission != null && emission.botId == 7L && type.equals(emission.type)
                    && payloadCheck.test(emission.payload)) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    private static final class RecordingLiveEventBus extends LiveEventBus {
        private final AtomicReference<Emission> last = new AtomicReference<>();

        @Override
        public void emit(long botId, String type, Object payload) {
            last.set(new Emission(botId, type, payload));
        }
    }

    private record Emission(long botId, String type, Object payload) {
    }
}
