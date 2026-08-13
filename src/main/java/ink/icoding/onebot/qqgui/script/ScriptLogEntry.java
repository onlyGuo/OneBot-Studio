package ink.icoding.onebot.qqgui.script;

import java.time.Instant;

public record ScriptLogEntry(
        long sequence,
        Instant timestamp,
        ScriptLogLevel level,
        String message
) {
}
