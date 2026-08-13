package ink.icoding.onebot.qqgui.script;

public record ScriptUpdateResponse(
        BotScriptView script,
        boolean valid,
        boolean activated,
        String error
) {
}
