package ink.icoding.onebot.qqgui.script;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Bounded server-side HTTP capability exposed to one bot script. */
public final class ScriptHttpBridge {
    private static final int MAX_BODY_BYTES = 10 * 1024 * 1024;
    private static final int MAX_STREAM_EVENTS = 100_000;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public Object request(Object options) {
        RequestOptions request = options(options);
        try {
            HttpResponse<InputStream> response = client.send(build(request), HttpResponse.BodyHandlers.ofInputStream());
            byte[] bytes = readLimited(response.body());
            String text = new String(bytes, StandardCharsets.UTF_8);
            Object data = text;
            String contentType = response.headers().firstValue("content-type").orElse("");
            if (contentType.toLowerCase(Locale.ROOT).contains("json")) {
                try {
                    data = ScriptValueConverter.toPlainJava(JSON.readTree(text));
                } catch (JsonProcessingException ignored) {
                    // Keep malformed JSON available as text to the script.
                }
            }
            Map<String, Object> result = baseResponse(response);
            result.put("body", data);
            result.put("text", text);
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP request interrupted", exception);
        } catch (IOException exception) {
            throw new IllegalStateException("HTTP request failed: " + safeMessage(exception), exception);
        }
    }

    public Object stream(Object options, StreamConsumer consumer) {
        if (consumer == null) throw new IllegalArgumentException("stream callback is required");
        RequestOptions request = options(options);
        try {
            HttpResponse<InputStream> response = client.send(build(request), HttpResponse.BodyHandlers.ofInputStream());
            int count = switch (request.mode()) {
                case "raw" -> readRaw(response.body(), consumer);
                case "lines", "json-lines", "ndjson" -> readLines(response.body(), consumer,
                        !"lines".equals(request.mode()));
                default -> readSse(response.body(), consumer);
            };
            Map<String, Object> result = baseResponse(response);
            result.put("eventCount", count);
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP stream interrupted", exception);
        } catch (IOException exception) {
            throw new IllegalStateException("HTTP stream failed: " + safeMessage(exception), exception);
        }
    }

    private HttpRequest build(RequestOptions options) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(options.uri()).timeout(options.timeout());
        options.headers().forEach(builder::header);
        String method = options.method();
        HttpRequest.BodyPublisher body = options.body() == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(options.body(), StandardCharsets.UTF_8);
        return builder.method(method, body).build();
    }

    @SuppressWarnings("unchecked")
    private RequestOptions options(Object input) {
        if (!(input instanceof Map<?, ?> map)) throw new IllegalArgumentException("HTTP options must be an object");
        URI uri = httpUri(string(map.get("url")));
        String method = string(map.get("method"));
        method = method == null || method.isBlank() ? "GET" : method.trim().toUpperCase(Locale.ROOT);
        if (!method.matches("[A-Z]{1,20}")) throw new IllegalArgumentException("Invalid HTTP method");
        Map<String, String> headers = new LinkedHashMap<>();
        Object headerValue = map.get("headers");
        if (headerValue instanceof Map<?, ?> values) {
            for (var entry : values.entrySet()) {
                String name = String.valueOf(entry.getKey()).trim();
                if (name.equalsIgnoreCase("host") || name.equalsIgnoreCase("content-length")
                        || name.contains("\r") || name.contains("\n")) continue;
                String value = string(entry.getValue());
                if (value != null && !value.contains("\r") && !value.contains("\n")) headers.put(name, value);
            }
        }
        Object rawBody = map.get("body");
        String body = null;
        if (rawBody != null) {
            if (rawBody instanceof String text) body = text;
            else {
                try {
                    body = JSON.writeValueAsString(rawBody);
                    headers.putIfAbsent("Content-Type", "application/json");
                } catch (JsonProcessingException exception) {
                    throw new IllegalArgumentException("HTTP body is not JSON serializable", exception);
                }
            }
        }
        long timeoutMs = number(map.get("timeoutMs"), 60_000L);
        timeoutMs = Math.max(100L, Math.min(timeoutMs, 300_000L));
        String mode = string(map.get("mode"));
        mode = mode == null ? "sse" : mode.trim().toLowerCase(Locale.ROOT);
        return new RequestOptions(uri, method, headers, body, Duration.ofMillis(timeoutMs), mode);
    }

    private int readSse(InputStream input, StreamConsumer consumer) throws IOException {
        int count = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String id = null;
            String type = null;
            Long retry = null;
            List<String> data = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    if (!data.isEmpty() || id != null || type != null || retry != null) {
                        consumer.accept(sseEvent(id, type, retry, data));
                        if (++count > MAX_STREAM_EVENTS) throw new IOException("HTTP stream contains too many events");
                    }
                    id = null; type = null; retry = null; data.clear();
                    continue;
                }
                if (line.startsWith(":")) continue;
                int separator = line.indexOf(':');
                String field = separator < 0 ? line : line.substring(0, separator);
                String value = separator < 0 ? "" : line.substring(separator + 1);
                if (value.startsWith(" ")) value = value.substring(1);
                switch (field) {
                    case "data" -> data.add(value);
                    case "event" -> type = value;
                    case "id" -> id = value;
                    case "retry" -> { try { retry = Long.parseLong(value); } catch (NumberFormatException ignored) {} }
                    default -> { }
                }
            }
            if (!data.isEmpty() || id != null || type != null || retry != null) {
                consumer.accept(sseEvent(id, type, retry, data));
                count++;
            }
        }
        return count;
    }

    private Map<String, Object> sseEvent(String id, String type, Long retry, List<String> lines) {
        String text = String.join("\n", lines);
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("data", parseJson(text));
        event.put("text", text);
        if (id != null) event.put("id", id);
        if (type != null) event.put("event", type);
        if (retry != null) event.put("retry", retry);
        return event;
    }

    private int readLines(InputStream input, StreamConsumer consumer, boolean json) throws IOException {
        int count = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) continue;
                consumer.accept(Map.of("data", json ? parseJson(line) : line, "text", line));
                if (++count > MAX_STREAM_EVENTS) throw new IOException("HTTP stream contains too many events");
            }
        }
        return count;
    }

    private int readRaw(InputStream input, StreamConsumer consumer) throws IOException {
        int count = 0;
        int total = 0;
        try (input) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                total += read;
                if (total > MAX_BODY_BYTES) throw new IOException("HTTP stream exceeds 10 MiB");
                String chunk = new String(buffer, 0, read, StandardCharsets.UTF_8);
                consumer.accept(Map.of("data", chunk, "text", chunk));
                if (++count > MAX_STREAM_EVENTS) throw new IOException("HTTP stream contains too many chunks");
            }
        }
        return count;
    }

    private Object parseJson(String text) {
        try {
            return ScriptValueConverter.toPlainJava(JSON.readTree(text));
        } catch (Exception ignored) {
            return text;
        }
    }

    private Map<String, Object> baseResponse(HttpResponse<?> response) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", response.statusCode());
        result.put("ok", response.statusCode() >= 200 && response.statusCode() < 300);
        Map<String, Object> headers = new LinkedHashMap<>();
        response.headers().map().forEach((key, value) -> headers.put(key, List.copyOf(value)));
        result.put("headers", headers);
        result.put("url", response.uri().toString());
        return result;
    }

    private byte[] readLimited(InputStream input) throws IOException {
        try (input) {
            byte[] buffer = new byte[8192];
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            int total = 0;
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if ((total += read) > MAX_BODY_BYTES) throw new IOException("HTTP response exceeds 10 MiB");
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private URI httpUri(String value) {
        try {
            URI uri = URI.create(value == null ? "" : value.trim());
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null) throw new IllegalArgumentException();
            return uri;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("HTTP url must be a valid http:// or https:// URL");
        }
    }

    private static String string(Object value) { return value == null ? null : String.valueOf(value); }
    private static long number(Object value, long fallback) {
        if (value instanceof Number number) return number.longValue();
        try { return value == null ? fallback : Long.parseLong(String.valueOf(value)); }
        catch (NumberFormatException ignored) { return fallback; }
    }
    private static String safeMessage(Throwable error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    @FunctionalInterface
    public interface StreamConsumer { void accept(Object event); }
    private record RequestOptions(URI uri, String method, Map<String, String> headers, String body,
                                  Duration timeout, String mode) { }
}
