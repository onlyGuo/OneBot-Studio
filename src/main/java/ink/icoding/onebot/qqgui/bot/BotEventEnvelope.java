package ink.icoding.onebot.qqgui.bot;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record BotEventEnvelope(long botId, Map<String, Object> rawEvent) {
    public BotEventEnvelope {
        rawEvent = rawEvent == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(rawEvent));
    }
}
