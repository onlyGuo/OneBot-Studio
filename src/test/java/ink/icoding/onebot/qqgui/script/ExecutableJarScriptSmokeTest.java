package ink.icoding.onebot.qqgui.script;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Opt-in production archive smoke test.
 *
 * <p>Run after {@code package} with:
 * {@code -Donebot.executable.jar=target/onebot-studio-0.0.1-SNAPSHOT.jar}.</p>
 */
@EnabledIfSystemProperty(named = "onebot.executable.jar", matches = ".+")
class ExecutableJarScriptSmokeTest {

    private static final Pattern PASSWORD = Pattern.compile("临时密码:\\s*(\\S+)");
    private static final Pattern BOT_ID = Pattern.compile("\\\"id\\\"\\s*:\\s*(\\d+)");

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    void firstScriptGetActivatesGraalFromExecutableJar() throws Exception {
        Path jar = Paths.get(System.getProperty("onebot.executable.jar")).toAbsolutePath().normalize();
        assertTrue(Files.isRegularFile(jar), "Executable jar does not exist: " + jar);

        Path work = Files.createTempDirectory("onebot-executable-jar-smoke-");
        Path data = Files.createDirectories(work.resolve("data"));
        Path unpack = Files.createDirectories(work.resolve("unpack"));
        int port = freePort();
        StringBuilder output = new StringBuilder();
        CompletableFuture<String> initialPassword = new CompletableFuture<>();
        CompletableFuture<Void> started = new CompletableFuture<>();

        Process process = null;
        Thread outputReader = null;
        try {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            ProcessBuilder builder = new ProcessBuilder(
                    java,
                    "-Djava.io.tmpdir=" + unpack,
                    "-jar",
                    jar.toString(),
                    "--server.port=" + port
            );
            builder.environment().put("ONEBOT_DATA_DIR", data.toString());
            builder.redirectErrorStream(true);
            process = builder.start();
            Process runningProcess = process;
            outputReader = new Thread(() -> readOutput(runningProcess, output, initialPassword, started),
                    "executable-jar-smoke-output");
            outputReader.setDaemon(true);
            outputReader.start();

            String password = initialPassword.get(30, TimeUnit.SECONDS);
            started.get(30, TimeUnit.SECONDS);
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            URI base = URI.create("http://127.0.0.1:" + port);

            HttpResponse<String> login = post(http, base.resolve("/api/auth/login"),
                    "{\"username\":\"admin\",\"password\":\"" + json(password) + "\"}", null);
            assertStatus(200, login, output);
            String cookie = cookie(login);

            String replacement = "JarSmoke@2026SecureValue";
            HttpResponse<String> changed = post(http, base.resolve("/api/auth/change-password"),
                    "{\"currentPassword\":\"" + json(password) + "\","
                            + "\"newPassword\":\"" + replacement + "\","
                            + "\"confirmPassword\":\"" + replacement + "\"}", cookie);
            assertStatus(200, changed, output);
            cookie = cookie(changed);

            HttpResponse<String> created = post(http, base.resolve("/api/bots"),
                    "{\"name\":\"Executable Jar Smoke\","
                            + "\"wsUrl\":\"ws://127.0.0.1:65534\",\"autoConnect\":false}", cookie);
            assertStatus(201, created, output);
            Matcher id = BOT_ID.matcher(created.body());
            assertTrue(id.find(), () -> "Bot id missing from response: " + created.body());

            HttpRequest scriptRequest = HttpRequest.newBuilder(base.resolve("/api/bots/" + id.group(1) + "/script"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Cookie", cookie)
                    .GET()
                    .build();
            HttpResponse<String> script = http.send(scriptRequest, HttpResponse.BodyHandlers.ofString());
            assertStatus(200, script, output);
            assertTrue(script.body().contains("\"running\":true"), script.body());
            assertTrue(script.body().contains("\"lastError\":null"), script.body());

            HttpRequest saveRequest = HttpRequest.newBuilder(
                            base.resolve("/api/bots/" + id.group(1) + "/script"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Cookie", cookie)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(
                            "{\"code\":\"console.log('executable-save-ok');\",\"activate\":true}"))
                    .build();
            HttpResponse<String> saved = http.send(saveRequest, HttpResponse.BodyHandlers.ofString());
            assertStatus(200, saved, output);
            assertTrue(saved.body().contains("\"valid\":true"), saved.body());
            assertTrue(saved.body().contains("\"activated\":true"), saved.body());
            assertTrue(saved.body().contains("\"running\":true"), saved.body());

            HttpRequest logRequest = HttpRequest.newBuilder(
                            base.resolve("/api/bots/" + id.group(1) + "/script/logs?after=0&limit=100"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Cookie", cookie)
                    .GET()
                    .build();
            HttpResponse<String> scriptLogs = http.send(logRequest, HttpResponse.BodyHandlers.ofString());
            assertStatus(200, scriptLogs, output);
            assertTrue(scriptLogs.body().contains("executable-save-ok"), scriptLogs.body());

            String logs = output.toString();
            assertFalse(logs.contains("Error accessing configuration file"), logs);
            assertFalse(logs.contains("Could not initialize class org.graalvm.polyglot.Engine$ImplHolder"), logs);
            assertTrue(hasUnpackedGraalJar(unpack),
                    "Spring Boot did not unpack the Graal runtime beneath " + unpack);
        } finally {
            if (process != null) {
                process.destroy();
                if (!process.waitFor(5, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    process.waitFor(5, TimeUnit.SECONDS);
                }
            }
            if (outputReader != null) {
                outputReader.join(2_000);
            }
            deleteRecursively(work);
        }
    }

    private static HttpResponse<String> post(HttpClient client, URI uri, String json, String cookie)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json");
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return client.send(request.POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String cookie(HttpResponse<?> response) {
        String setCookie = response.headers().firstValue("Set-Cookie")
                .orElseThrow(() -> new AssertionError("Response did not set a session cookie"));
        int separator = setCookie.indexOf(';');
        return separator < 0 ? setCookie : setCookie.substring(0, separator);
    }

    private static void assertStatus(int expected, HttpResponse<String> response, StringBuilder output) {
        assertEquals(expected, response.statusCode(),
                () -> "Unexpected HTTP response: " + response.body() + "\nProcess output:\n" + output);
    }

    private static void readOutput(
            Process process,
            StringBuilder output,
            CompletableFuture<String> password,
            CompletableFuture<Void> started
    ) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                synchronized (output) {
                    output.append(line).append('\n');
                }
                Matcher matcher = PASSWORD.matcher(line);
                if (matcher.find()) {
                    password.complete(matcher.group(1));
                }
                if (line.contains("Started OneBotQqGuiApplication")) {
                    started.complete(null);
                }
            }
            if (!password.isDone() || !started.isDone()) {
                IllegalStateException stopped = new IllegalStateException(
                        "Executable jar stopped before startup completed:\n" + output);
                password.completeExceptionally(stopped);
                started.completeExceptionally(stopped);
            }
        } catch (IOException exception) {
            password.completeExceptionally(exception);
            started.completeExceptionally(exception);
        }
    }

    private static boolean hasUnpackedGraalJar(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            return paths.anyMatch(path -> path.getFileName().toString().contains("truffle-api-24.2.1.jar"));
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String json(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static void deleteRecursively(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Test temp files are best-effort cleanup only.
                }
            });
        } catch (IOException ignored) {
            // Test temp files are best-effort cleanup only.
        }
    }
}
