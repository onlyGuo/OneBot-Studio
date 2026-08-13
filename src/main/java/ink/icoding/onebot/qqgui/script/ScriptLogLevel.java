package ink.icoding.onebot.qqgui.script;

import java.util.Locale;

public enum ScriptLogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR;

    static ScriptLogLevel fromScript(String value) {
        if (value == null) {
            return INFO;
        }
        try {
            return valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return INFO;
        }
    }
}
