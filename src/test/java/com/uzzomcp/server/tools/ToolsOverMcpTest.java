package com.uzzomcp.server.tools;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * The tools of a tool jar, listed and called by an MCP client over Streamable HTTP
 * (tools/US-000002).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ToolsOverMcpTest {

    private static final String INITIALIZE_REQUEST = """
        {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"uzzo-mcp-test","version":"0.0.0"}}}
        """;

    private static final String INITIALIZED_NOTIFICATION = """
        {"jsonrpc":"2.0","method":"notifications/initialized"}
        """;

    private static final String LIST_TOOLS_REQUEST = """
        {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
        """;

    private static final String CALL_ECHO_REQUEST = """
        {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"Echo","arguments":{}}}
        """;

    private static final Path TOOLS = createToolsDirectory();

    private final HttpClient client = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    private int port;

    @DynamicPropertySource
    static void toolsDirectory(DynamicPropertyRegistry registry) {
        registry.add("uzzo.tools.dir", TOOLS::toString);
    }

    @Test
    void tool_of_a_jar_is_listed() throws Exception {
        String sessionId = openSession();

        HttpResponse<String> response = post(LIST_TOOLS_REQUEST, sessionId);

        then(response.statusCode()).isEqualTo(200);
        then(response.body()).contains("\"name\":\"Echo\"").contains("Says hello");
    }

    @Test
    void tool_of_a_jar_can_be_called() throws Exception {
        String sessionId = openSession();

        HttpResponse<String> response = post(CALL_ECHO_REQUEST, sessionId);

        then(response.statusCode()).isEqualTo(200);
        then(response.body()).contains("hello from the jar");
    }

    // --------------------------------------------------------------- helpers

    private static Path createToolsDirectory() {
        try {
            Path directory = Files.createTempDirectory("uzzo-tools-");
            TestToolJars.create(directory, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);
            return directory;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private String openSession() throws Exception {
        HttpResponse<String> response = post(INITIALIZE_REQUEST, null);
        then(response.statusCode()).isEqualTo(200);

        String sessionId = response.headers().firstValue("Mcp-Session-Id").orElseThrow();
        then(post(INITIALIZED_NOTIFICATION, sessionId).statusCode()).isBetween(200, 299);
        return sessionId;
    }

    private HttpResponse<String> post(String body, String sessionId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .POST(HttpRequest.BodyPublishers.ofString(body));

        if (sessionId != null) {
            request.header("Mcp-Session-Id", sessionId);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
