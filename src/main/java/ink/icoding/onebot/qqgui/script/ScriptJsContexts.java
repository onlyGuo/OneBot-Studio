package ink.icoding.onebot.qqgui.script;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/** Creates Graal contexts without inheriting incompatible GraalVM system modules. */
final class ScriptJsContexts {

    private static final String IMPLEMENTATION =
            "ink.icoding.onebot.qqgui.script.graal.GraalScriptContextFactory";
    private static final ScriptJsContext.Factory FACTORY = loadFactory();

    private ScriptJsContexts() {
    }

    static ScriptJsContext create(BotScriptBridge botBridge, ScriptConsoleBridge consoleBridge,
                                  ScriptHttpBridge httpBridge, ScriptLlmBridge llmBridge) {
        return FACTORY.create(botBridge, consoleBridge, httpBridge, llmBridge);
    }

    private static ScriptJsContext.Factory loadFactory() {
        try {
            // Native attach is not required by this sandboxed embedding. Some
            // stock JDKs cannot expose the attach mechanism to an isolated
            // loader; keep that expected fallback from polluting application
            // logs while still honoring an explicit operator setting.
            if (System.getProperty("polyglotimpl.AttachLibraryFailureAction") == null) {
                System.setProperty("polyglotimpl.AttachLibraryFailureAction", "ignore");
            }
            // Oracle GraalVM 17 ships an older libgraal native runtime. Even
            // after isolating Java classes, letting Truffle 24 attach to that
            // native library would mix incompatible JNI entry points. Select
            // Truffle's safe interpreter runtime only for this legacy layout.
            if (ModuleLayer.boot().findModule("org.graalvm.truffle").isPresent()) {
                System.setProperty("truffle.UseFallbackRuntime", "true");
            }
            ClassLoader parent = ScriptJsContexts.class.getClassLoader();
            ClassLoader isolated = new GraalClassLoader(parent);
            Class<?> implementation = Class.forName(IMPLEMENTATION, true, isolated);
            return (ScriptJsContext.Factory) implementation.getConstructor().newInstance();
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            throw new ExceptionInInitializerError(cause);
        } catch (ReflectiveOperationException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    /**
     * GraalVM 17 exposes old org.graalvm.* and com.oracle.truffle.* modules
     * from the runtime image. A normal parent-first application class loader
     * therefore never reaches the matching engine bundled in the executable
     * JAR. This loader only reverses delegation for the script engine itself.
     */
    private static final class GraalClassLoader extends ClassLoader {

        private static final List<String> CLASS_PREFIXES = List.of(
                "ink.icoding.onebot.qqgui.script.graal.",
                "org.graalvm.",
                "com.oracle.truffle.",
                "com.oracle.js.",
                "com.oracle.svm.",
                "jdk.graal.compiler."
        );
        private static final List<String> RESOURCE_PREFIXES = List.of(
                "ink/icoding/onebot/qqgui/script/graal/",
                "org/graalvm/",
                "com/oracle/truffle/",
                "com/oracle/js/",
                "com/oracle/svm/",
                "jdk/graal/compiler/",
                "META-INF/truffle/"
        );

        GraalClassLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!isIsolatedClass(name)) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    try {
                        loaded = defineIsolatedClass(name);
                    } catch (ClassNotFoundException ignored) {
                        loaded = super.loadClass(name, false);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }

        @Override
        public URL getResource(String name) {
            if (isIsolatedResource(name)) {
                List<URL> resources = isolatedResources(name);
                if (!resources.isEmpty()) {
                    return resources.get(0);
                }
            }
            return super.getResource(name);
        }

        @Override
        public Enumeration<URL> getResources(String name) throws IOException {
            if (isIsolatedResource(name)) {
                List<URL> resources = isolatedResources(name);
                if (!resources.isEmpty()) {
                    return Collections.enumeration(resources);
                }
            }
            return super.getResources(name);
        }

        private Class<?> defineIsolatedClass(String name) throws ClassNotFoundException {
            String resourceName = name.replace('.', '/') + ".class";
            URL resource = firstApplicationResource(resourceName);
            if (resource == null) {
                throw new ClassNotFoundException(name);
            }
            try (InputStream input = resource.openStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                input.transferTo(output);
                byte[] bytes = output.toByteArray();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException exception) {
                throw new ClassNotFoundException(name, exception);
            }
        }

        private List<URL> isolatedResources(String name) {
            try {
                List<URL> result = new ArrayList<>();
                Enumeration<URL> candidates = getParent().getResources(name);
                while (candidates.hasMoreElements()) {
                    URL candidate = candidates.nextElement();
                    if (!"jrt".equalsIgnoreCase(candidate.getProtocol())) {
                        result.add(candidate);
                    }
                }
                return result;
            } catch (IOException exception) {
                return List.of();
            }
        }

        private URL firstApplicationResource(String name) {
            List<URL> resources = isolatedResources(name);
            return resources.isEmpty() ? null : resources.get(0);
        }

        private boolean isIsolatedClass(String name) {
            return CLASS_PREFIXES.stream().anyMatch(name::startsWith);
        }

        private boolean isIsolatedResource(String name) {
            if (RESOURCE_PREFIXES.stream().anyMatch(name::startsWith)) {
                return true;
            }
            if (!name.startsWith("META-INF/services/")) {
                return false;
            }
            String service = name.substring("META-INF/services/".length());
            return service.startsWith("org.graalvm.")
                    || service.startsWith("com.oracle.truffle.")
                    || service.startsWith("com.oracle.js.")
                    || service.startsWith("jdk.graal.");
        }
    }
}
