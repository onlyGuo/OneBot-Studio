package ink.icoding.onebot.qqgui.script;

public record ScriptActivationResult(
        boolean success,
        long version,
        String error
) {
    static ScriptActivationResult success(long version) {
        return new ScriptActivationResult(true, version, null);
    }

    static ScriptActivationResult failure(long version, String error) {
        return new ScriptActivationResult(false, version, error);
    }
}
