package ste.uzzo.mcp.server.sandbox;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;

import ste.uzzo.mcp.server.UzzoMcpApplication;
import ste.uzzo.mcp.server.tools.TestToolJars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * The whole server, started with the SecurityManager installed, answers an MCP client and
 * runs a tool of a tool jar (sandbox/US-000005): the sandbox is transparent for the server.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class ServerUnderSandboxTest {

    @TempDir
    Path tools;

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
    }

    @Test
    void mcp_client_connects_lists_and_calls_tools_while_the_sandbox_is_active() throws Exception {
        TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);
        new SandboxInstaller().install();

        try (ConfigurableApplicationContext context =
                 SpringApplication.run(UzzoMcpApplication.class, "--server.port=0", "--uzzo.tools.dir=" + tools)) {
            int port = Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
            HttpClient client = HttpClient.newHttpClient();

            HttpResponse<String> initialize = post(client, port, null, """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"uzzo-mcp-test","version":"0.0.0"}}}
                """);
            then(initialize.statusCode()).isEqualTo(200);
            String session = initialize.headers().firstValue("Mcp-Session-Id").orElseThrow();
            post(client, port, session, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");

            HttpResponse<String> list = post(client, port, session, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}");
            then(list.statusCode()).isEqualTo(200);
            then(list.body()).contains("\"name\":\"Echo\"");

            HttpResponse<String> call = post(client, port, session,
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"Echo\",\"arguments\":{}}}");
            then(call.statusCode()).isEqualTo(200);
            then(call.body()).contains("hello from the jar");
        }
    }

    @Test
    void denied_and_failed_calls_come_back_as_tool_errors_and_the_session_survives() throws Exception {
        TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);
        TestToolJars.create(tools, "connect.jar", "ConnectTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class ConnectTool {
                @Tool(name = "Connect", value = "Tries to connect")
                public String run() throws Exception {
                    try (java.net.Socket s = new java.net.Socket("localhost", 80)) { return "connected"; }
                }
            }
            """);
        TestToolJars.create(tools, "boom.jar", "BoomTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class BoomTool {
                @Tool(name = "Boom", value = "Always fails")
                public String run() { throw new IllegalStateException("secret internal detail"); }
            }
            """);
        new SandboxInstaller().install();

        try (ConfigurableApplicationContext context =
                 SpringApplication.run(UzzoMcpApplication.class, "--server.port=0", "--uzzo.tools.dir=" + tools)) {
            int port = Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
            HttpClient client = HttpClient.newHttpClient();
            String session = openSession(client, port);

            HttpResponse<String> denied = call(client, port, session, "Connect", 2);
            then(denied.statusCode()).isEqualTo(200);
            then(denied.body()).contains("\"isError\":true")
                .contains("Tool Connect: execution denied by the server's security policy")
                .doesNotContain("SocketPermission").doesNotContain("connect.jar")
                .doesNotContain("SecurityException").doesNotContain("\\tat ");

            HttpResponse<String> failed = call(client, port, session, "Boom", 3);
            then(failed.body()).contains("\"isError\":true")
                .contains("Tool Boom: execution failed")
                .doesNotContain("secret internal detail").doesNotContain("IllegalStateException");

            HttpResponse<String> ok = call(client, port, session, "Echo", 4);
            then(ok.body()).contains("hello from the jar").doesNotContain("\"isError\":true");
        }
    }

    @Test
    void the_session_id_of_the_mcp_client_reaches_the_call_context_of_the_tool() throws Exception {
        TestToolJars.create(tools, "who.jar", "WhoTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class WhoTool {
                @Tool(name = "Who", value = "Reports the call context")
                public String run() { return ste.uzzo.mcp.server.sandbox.ContextProbe.describe(); }
            }
            """);
        new SandboxInstaller().install();

        try (ConfigurableApplicationContext context =
                 SpringApplication.run(UzzoMcpApplication.class, "--server.port=0", "--uzzo.tools.dir=" + tools)) {
            int port = Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
            HttpClient client = HttpClient.newHttpClient();
            String first = openSession(client, port);
            String second = openSession(client, port);

            then(call(client, port, first, "Who", 2).body()).contains(first + "|null|");
            then(call(client, port, second, "Who", 2).body()).contains(second + "|null|");
        }
    }

    @Test
    void a_tool_call_keeps_the_session_and_a_delete_from_the_client_ends_it_with_its_grants() throws Exception {
        TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);
        new SandboxInstaller().install();

        try (ConfigurableApplicationContext context =
                 SpringApplication.run(UzzoMcpApplication.class, "--server.port=0", "--uzzo.tools.dir=" + tools)) {
            int port = Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
            SessionRegistry sessions = context.getBean(SessionRegistry.class);
            GrantStore grants = context.getBean(GrantStore.class);
            HttpClient client = HttpClient.newHttpClient();
            String session = openSession(client, port);
            then(sessions.isActive(session)).isTrue(); // known as soon as the server has accepted the request that opens it

            call(client, port, session, "Echo", 2);
            grants.add(session, "fs:ro:/home/ste", Lifetime.SESSION);
            then(sessions.isActive(session)).isTrue();

            HttpRequest delete = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .timeout(Duration.ofSeconds(10))
                .header("Mcp-Session-Id", session)
                .DELETE()
                .build();
            client.send(delete, HttpResponse.BodyHandlers.ofString());

            then(sessions.isActive(session)).isFalse();
            try (CallContext call = CallContext.begin(session, null, "c1")) {
                then(grants.find(call, "fs:ro:/home/ste")).isEmpty();
            }
        }
    }

    private static String openSession(HttpClient client, int port) throws Exception {
        HttpResponse<String> initialize = post(client, port, null, """
            {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"uzzo-mcp-test","version":"0.0.0"}}}
            """);
        then(initialize.statusCode()).isEqualTo(200);
        String session = initialize.headers().firstValue("Mcp-Session-Id").orElseThrow();
        post(client, port, session, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
        return session;
    }

    private static HttpResponse<String> call(HttpClient client, int port, String session, String tool, int id) throws Exception {
        return post(client, port, session,
            "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"tools/call\",\"params\":{\"name\":\"" + tool + "\",\"arguments\":{}}}");
    }

    private static HttpResponse<String> post(HttpClient client, int port, String session, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .POST(HttpRequest.BodyPublishers.ofString(body));
        if (session != null) {
            request.header("Mcp-Session-Id", session);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
