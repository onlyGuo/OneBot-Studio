package ink.icoding.onebot.qqgui.script;

import java.util.List;

public record ScriptLogPage(
        List<ScriptLogEntry> items,
        long nextSequence,
        boolean truncated
) {
}
