package ste.uzzo.mcp.server;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * Verifies the MCP endpoint over Streamable HTTP (transport/US-000001).
 * <p>
 * The tests talk plain JSON-RPC over the JDK HTTP client, so they do not depend
 * on the package layout of the MCP SDK client.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class McpStreamableHttpEndpointTest {

    private static final String INITIALIZE_REQUEST = """
        {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"uzzo-mcp-test","version":"0.0.0"}}}
        """;

    private static final String INITIALIZED_NOTIFICATION = """
        {"jsonrpc":"2.0","method":"notifications/initialized"}
        """;

    private static final String LIST_TOOLS_REQUEST = """
        {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
        """;

    private final HttpClient client = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    private int port;

    @Test
    void initialize_session_replies_with_capabilities_including_tools() throws Exception {
        HttpResponse<String> response = post(INITIALIZE_REQUEST, null);

        then(response.statusCode()).isEqualTo(200);
        then(response.body()).contains("\"capabilities\"").contains("\"tools\"");

        var sessionId = response.headers().firstValue("Mcp-Session-Id");
        then(sessionId).isPresent();

        HttpResponse<String> initialized = post(INITIALIZED_NOTIFICATION, sessionId.get());
        then(initialized.statusCode()).isBetween(200, 299);
    }

    @Test
    void list_tools_has_only_the_registration_tool_when_no_tool_jar_is_loaded() throws Exception {
        String sessionId = openSession();

        HttpResponse<String> response = post(LIST_TOOLS_REQUEST, sessionId);

        then(response.statusCode()).isEqualTo(200);
        then(response.body()).contains("\"name\":\"register_agent\"");
    }

    @Test
    void malformed_request_is_rejected_and_server_keeps_running() throws Exception {
        HttpResponse<String> response = post("this is not a json-rpc message", null);

        then(response.statusCode()).isBetween(400, 499);

        HttpResponse<String> next = post(INITIALIZE_REQUEST, null);
        then(next.statusCode()).isEqualTo(200);
    }

    // --------------------------------------------------------------- helpers

    private String openSession() throws Exception {
        HttpResponse<String> response = post(INITIALIZE_REQUEST, null);
        then(response.statusCode()).isEqualTo(200);

        String sessionId = response.headers().firstValue("Mcp-Session-Id").orElseThrow();
        HttpResponse<String> initialized = post(INITIALIZED_NOTIFICATION, sessionId);
        then(initialized.statusCode()).isBetween(200, 299);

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
