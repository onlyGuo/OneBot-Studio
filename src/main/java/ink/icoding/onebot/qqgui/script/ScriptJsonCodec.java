package ink.icoding.onebot.qqgui.script;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Jackson 2 is intentionally private here because onebot4j-sdk 1.0.1 uses it. */
final class ScriptJsonCodec {

    private final ObjectMapper mapper = new ObjectMapper();

    String write(Object value) {
        try {
            return mapper.writeValueAsString(ScriptValueConverter.toPlainJava(value));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Could not encode script event", exception);
        }
    }
}
