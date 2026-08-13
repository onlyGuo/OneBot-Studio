package ink.icoding.onebot.qqgui.script.graal;

import ink.icoding.onebot.qqgui.script.BotScriptBridge;
import ink.icoding.onebot.qqgui.script.ScriptConsoleBridge;
import ink.icoding.onebot.qqgui.script.ScriptJsContext;
import ink.icoding.onebot.qqgui.script.ScriptHttpBridge;
import ink.icoding.onebot.qqgui.script.ScriptLlmBridge;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.EnvironmentAccess;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.IOAccess;

import java.io.OutputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The only class that directly links against the embedded Graal/Truffle stack. */
public final class GraalScriptContextFactory implements ScriptJsContext.Factory {

    private static final int MAX_DEPTH = 32;
    private static final int MAX_ITEMS = 100_000;
    private static final HostAccess SCRIPT_HOST_ACCESS = hostAccess();

    public GraalScriptContextFactory() {
    }

    @Override
    public ScriptJsContext create(BotScriptBridge botBridge, ScriptConsoleBridge consoleBridge,
                                  ScriptHttpBridge httpBridge, ScriptLlmBridge llmBridge) {
        BotBridgeAdapter safeBotBridge = new BotBridgeAdapter(botBridge);
        ConsoleBridgeAdapter safeConsoleBridge = new ConsoleBridgeAdapter(consoleBridge);
        HttpBridgeAdapter safeHttpBridge = new HttpBridgeAdapter(httpBridge);
        LlmBridgeAdapter safeLlmBridge = new LlmBridgeAdapter(llmBridge);
        Context context;
        try {
            context = withIsolatedLoader(() -> Context.newBuilder("js")
                    .allowAllAccess(false)
                    .allowHostAccess(SCRIPT_HOST_ACCESS)
                    .allowHostClassLoading(false)
                    .allowHostClassLookup(ignored -> false)
                    .allowIO(IOAccess.NONE)
                    .allowNativeAccess(false)
                    .allowCreateThread(false)
                    .allowCreateProcess(false)
                    .allowEnvironmentAccess(EnvironmentAccess.NONE)
                    .allowPolyglotAccess(PolyglotAccess.NONE)
                    .useSystemExit(false)
                    .out(OutputStream.nullOutputStream())
                    .err(OutputStream.nullOutputStream())
                    .build());
        } catch (Throwable error) {
            throw scriptFailure(error);
        }
        context.getBindings("js").putMember("__botBridge", safeBotBridge);
        context.getBindings("js").putMember("__consoleBridge", safeConsoleBridge);
        context.getBindings("js").putMember("__httpBridge", safeHttpBridge);
        context.getBindings("js").putMember("__llmBridge", safeLlmBridge);
        return new GraalContext(context, llmBridge);
    }

    private static HostAccess hostAccess() {
        HostAccess.Builder builder = HostAccess.newBuilder(HostAccess.NONE)
                .allowArrayAccess(true)
                .allowListAccess(true)
                .allowMapAccess(true)
                .allowBigIntegerNumberAccess(true);
        allowDeclaredPublicMethods(builder, BotBridgeAdapter.class);
        allowDeclaredPublicMethods(builder, ConsoleBridgeAdapter.class);
        allowDeclaredPublicMethods(builder, HttpBridgeAdapter.class);
        allowDeclaredPublicMethods(builder, LlmBridgeAdapter.class);
        return builder.build();
    }

    private static void allowDeclaredPublicMethods(HostAccess.Builder builder, Class<?> type) {
        for (Method method : type.getDeclaredMethods()) {
            if (java.lang.reflect.Modifier.isPublic(method.getModifiers())) {
                builder.allowAccess(method);
            }
        }
    }

    private static <T> T withIsolatedLoader(CheckedSupplier<T> supplier) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(GraalScriptContextFactory.class.getClassLoader());
        try {
            return supplier.get();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private static RuntimeException scriptFailure(Throwable error) {
        Throwable detail = unwrap(error);
        if (detail instanceof PolyglotException polyglot) {
            StringBuilder message = new StringBuilder(polyglot.getMessage() == null
                    ? "JavaScript error"
                    : polyglot.getMessage());
            if (polyglot.getSourceLocation() != null) {
                message.append(" (line ")
                        .append(polyglot.getSourceLocation().getStartLine())
                        .append(", column ")
                        .append(polyglot.getSourceLocation().getStartColumn())
                        .append(')');
            }
            return new IllegalStateException(message.toString(), error);
        }
        if (detail instanceof RuntimeException runtime && detail == error) {
            return runtime;
        }
        String message = detail.getMessage();
        return new IllegalStateException(message == null || message.isBlank()
                ? detail.getClass().getName()
                : message, error);
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current
                && (current instanceof java.lang.reflect.InvocationTargetException
                || current instanceof ExceptionInInitializerError
                || current instanceof java.util.ServiceConfigurationError)) {
            current = current.getCause();
        }
        return current;
    }

    private static Object fromGuest(Object value) {
        return fromGuest(value, 0, new Counter());
    }

    private static Object fromGuest(Object value, int depth, Counter counter) {
        check(depth, counter);
        if (value == null) {
            return null;
        }
        if (value instanceof Value guest) {
            if (guest.isNull()) return null;
            if (guest.isBoolean()) return guest.asBoolean();
            if (guest.isString()) return guest.asString();
            if (guest.isNumber()) {
                if (guest.fitsInInt()) return guest.asInt();
                if (guest.fitsInLong()) return guest.asLong();
                if (guest.fitsInBigInteger()) return guest.asBigInteger();
                return guest.asDouble();
            }
            if (guest.hasArrayElements()) {
                long size = guest.getArraySize();
                if (size > MAX_ITEMS) throw new IllegalArgumentException("Array contains too many values");
                List<Object> result = new ArrayList<>((int) size);
                for (long index = 0; index < size; index++) {
                    result.add(fromGuest(guest.getArrayElement(index), depth + 1, counter));
                }
                return result;
            }
            if (guest.hasMembers()) {
                Map<String, Object> result = new LinkedHashMap<>();
                for (String key : guest.getMemberKeys()) {
                    check(depth, counter);
                    result.put(key, fromGuest(guest.getMember(key), depth + 1, counter));
                }
                return result;
            }
            if (guest.isHostObject()) {
                return fromHost(guest.asHostObject(), depth + 1, counter);
            }
            throw new IllegalArgumentException("Unsupported JavaScript value");
        }
        return fromHost(value, depth, counter);
    }

    private static Object fromHost(Object value, int depth, Counter counter) {
        check(depth, counter);
        if (value == null || value instanceof String || value instanceof Boolean
                || value instanceof Integer || value instanceof Long || value instanceof Double
                || value instanceof Float || value instanceof Short || value instanceof Byte
                || value instanceof BigInteger || value instanceof BigDecimal) {
            return value;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                result.put(String.valueOf(entry.getKey()), fromHost(entry.getValue(), depth + 1, counter));
            }
            return result;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> result = new ArrayList<>(collection.size());
            for (Object item : collection) {
                result.add(fromHost(item, depth + 1, counter));
            }
            return result;
        }
        if (value.getClass().isArray()) {
            int size = Array.getLength(value);
            List<Object> result = new ArrayList<>(size);
            for (int index = 0; index < size; index++) {
                result.add(fromHost(Array.get(value, index), depth + 1, counter));
            }
            return result;
        }
        return String.valueOf(value);
    }

    private static void check(int depth, Counter counter) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("Value nesting exceeds " + MAX_DEPTH);
        if (++counter.value > MAX_ITEMS) throw new IllegalArgumentException("Value contains too many items");
    }

    public static final class BotBridgeAdapter {
        private final BotScriptBridge delegate;

        BotBridgeAdapter(BotScriptBridge delegate) {
            this.delegate = delegate;
        }

        public Object call(String action, Object params) {
            return delegate.call(action, fromGuest(params));
        }

        public void emit(String type, Object payload) {
            delegate.emit(type, fromGuest(payload));
        }

        public long botId() {
            return delegate.botId();
        }
    }

    public static final class ConsoleBridgeAdapter {
        private final ScriptConsoleBridge delegate;

        ConsoleBridgeAdapter(ScriptConsoleBridge delegate) {
            this.delegate = delegate;
        }

        public void write(String level, String message) {
            delegate.write(level, message);
        }
    }

    public static final class HttpBridgeAdapter {
        private final ScriptHttpBridge delegate;
        HttpBridgeAdapter(ScriptHttpBridge delegate) { this.delegate = delegate; }
        public Object request(Object options) { return delegate.request(fromGuest(options)); }
        public Object stream(Object options, Value callback) {
            if (callback == null || !callback.canExecute()) throw new IllegalArgumentException("stream callback must be a function");
            return delegate.stream(fromGuest(options), event -> callback.executeVoid(toGuestValue(event)));
        }
    }

    private static Object toGuestValue(Object value) {
        if (value == null || value instanceof String || value instanceof Boolean || value instanceof Number) return value;
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (var entry : map.entrySet()) result.put(String.valueOf(entry.getKey()), toGuestValue(entry.getValue()));
            return org.graalvm.polyglot.proxy.ProxyObject.fromMap(result);
        }
        if (value instanceof Collection<?> collection) {
            return org.graalvm.polyglot.proxy.ProxyArray.fromList(collection.stream().map(GraalScriptContextFactory::toGuestValue).toList());
        }
        if (value.getClass().isArray()) {
            List<Object> result = new ArrayList<>();
            for (int index = 0; index < Array.getLength(value); index++) result.add(toGuestValue(Array.get(value, index)));
            return org.graalvm.polyglot.proxy.ProxyArray.fromList(result);
        }
        return String.valueOf(value);
    }


    public static final class LlmBridgeAdapter {
        private final ScriptLlmBridge delegate;
        LlmBridgeAdapter(ScriptLlmBridge delegate) { this.delegate = delegate; }
        public Object config() { return delegate.config(); }
        public String ask(String prompt) { return delegate.ask(prompt); }
        public String createSession(Object options) { return delegate.createSession(fromGuest(options)); }
        public String chat(String sessionId, String prompt) { return delegate.chat(sessionId, prompt); }
        public boolean closeSession(String sessionId) { return delegate.closeSession(sessionId); }
    }

    private static final class GraalContext implements ScriptJsContext {
        private final Context delegate;
        private final ScriptLlmBridge llmBridge;

        GraalContext(Context delegate, ScriptLlmBridge llmBridge) {
            this.delegate = delegate;
            this.llmBridge = llmBridge;
        }

        @Override
        public void eval(String source, String name, boolean internal) {
            try {
                withIsolatedLoader(() -> {
                    delegate.eval(Source.newBuilder("js", source, name)
                            .internal(internal)
                            .buildLiteral());
                    return null;
                });
            } catch (Throwable error) {
                throw scriptFailure(error);
            }
        }

        @Override
        public ScriptJsFunction binding(String name) {
            try {
                Value value = delegate.getBindings("js").getMember(name);
                return value == null ? null : new GraalFunction(value);
            } catch (Throwable error) {
                throw scriptFailure(error);
            }
        }

        @Override
        public void close(boolean cancelIfExecuting) {
            try {
                delegate.close(cancelIfExecuting);
            } finally {
                llmBridge.close();
            }
        }
    }

    private static final class GraalFunction implements ScriptJsContext.ScriptJsFunction {
        private final Value delegate;

        GraalFunction(Value delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean canExecute() {
            return delegate.canExecute();
        }

        @Override
        public void executeVoid(String argument) {
            try {
                withIsolatedLoader(() -> {
                    delegate.executeVoid(argument);
                    return null;
                });
            } catch (Throwable error) {
                throw scriptFailure(error);
            }
        }
    }

    @FunctionalInterface
    private interface CheckedSupplier<T> {
        T get();
    }

    private static final class Counter {
        private int value;
    }
}
