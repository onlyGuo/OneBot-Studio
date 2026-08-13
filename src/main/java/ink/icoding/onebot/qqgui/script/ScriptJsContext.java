package ink.icoding.onebot.qqgui.script;

/**
 * Class-loader-neutral boundary around a GraalJS context.
 *
 * <p>The implementation is deliberately loaded in an isolated child-first
 * class loader so an older GraalVM JDK cannot replace the application's
 * embedded Polyglot and Truffle classes with incompatible system modules.</p>
 */
public interface ScriptJsContext {

    void eval(String source, String name, boolean internal);

    ScriptJsFunction binding(String name);

    void close(boolean cancelIfExecuting);

    interface ScriptJsFunction {
        boolean canExecute();

        void executeVoid(String argument);
    }

    interface Factory {
        ScriptJsContext create(BotScriptBridge botBridge, ScriptConsoleBridge consoleBridge,
                               ScriptHttpBridge httpBridge, ScriptLlmBridge llmBridge);
    }
}
