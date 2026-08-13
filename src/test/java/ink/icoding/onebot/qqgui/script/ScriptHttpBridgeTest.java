package ink.icoding.onebot.qqgui.script;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptHttpBridgeTest {
    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/json", exchange -> {
            byte[] body = "{\"value\":42}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/sse", exchange -> {
            byte[] body = "event: token\nid: 7\ndata: {\"text\":\"hi\"}\n\ndata: [DONE]\n\n"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/ndjson", exchange -> {
            byte[] body = "{\"n\":1}\n{\"n\":2}\n".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void parsesJsonAndStandardSse() {
        ScriptHttpBridge bridge = new ScriptHttpBridge();
        Map<?, ?> response = (Map<?, ?>) bridge.request(Map.of("url", baseUrl + "/json"));
        assertEquals(200, response.get("status"));
        assertEquals(42, ((Number) ((Map<?, ?>) response.get("body")).get("value")).intValue());

        List<Object> events = new ArrayList<>();
        Map<?, ?> stream = (Map<?, ?>) bridge.stream(Map.of("url", baseUrl + "/sse"), events::add);
        assertEquals(2, ((Number) stream.get("eventCount")).intValue());
        assertEquals("token", ((Map<?, ?>) events.get(0)).get("event"));
        assertEquals("hi", ((Map<?, ?>) ((Map<?, ?>) events.get(0)).get("data")).get("text"));
    }

    @Test
    void parsesNonStandardJsonLineStream() {
        List<Object> events = new ArrayList<>();
        new ScriptHttpBridge().stream(Map.of("url", baseUrl + "/ndjson", "mode", "json-lines"), events::add);
        assertEquals(2, events.size());
        assertTrue(events.stream().allMatch(event -> ((Map<?, ?>) event).get("data") instanceof Map));
    }
}
