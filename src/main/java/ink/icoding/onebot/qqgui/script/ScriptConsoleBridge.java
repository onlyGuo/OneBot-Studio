package ink.icoding.onebot.qqgui.script;

public final class ScriptConsoleBridge {

    private final long botId;
    private final ScriptLogBuffer logs;

    ScriptConsoleBridge(long botId, ScriptLogBuffer logs) {
        this.botId = botId;
        this.logs = logs;
    }

    public void write(String level, String message) {
        logs.append(botId, ScriptLogLevel.fromScript(level), message);
    }
}
