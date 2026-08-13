package ink.icoding.onebot.qqgui.script;

import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptLogBufferTest {

    @Test
    void boundsEntriesAndExposesSequenceCursor() {
        ScriptLogBuffer buffer = new ScriptLogBuffer(100, Clock.systemUTC(), null);
        for (int index = 1; index <= 125; index++) {
            buffer.append(9L, ScriptLogLevel.INFO, "entry-" + index);
        }

        ScriptLogPage first = buffer.read(9L, 0, 50);
        assertEquals(50, first.items().size());
        assertEquals(26, first.items().get(0).sequence());
        assertFalse(first.truncated());

        ScriptLogPage behind = buffer.read(9L, 1, 200);
        assertTrue(behind.truncated());
        assertEquals(100, behind.items().size());
        assertEquals(125, behind.nextSequence());
    }
}
