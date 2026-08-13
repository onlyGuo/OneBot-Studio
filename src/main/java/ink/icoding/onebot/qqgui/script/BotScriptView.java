package ink.icoding.onebot.qqgui.script;

import java.time.Instant;

public record BotScriptView(
        long botId,
        String draftCode,
        String activeCode,
        boolean enabled,
        boolean running,
        long activeVersion,
        String lastError,
        Instant updatedAt,
        Instant activatedAt,
        boolean draftIsActive
) {
}
