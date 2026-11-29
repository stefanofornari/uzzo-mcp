package com.uzzomcp.server.sandbox;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import com.uzzomcp.server.tools.TestToolJars;
import com.uzzomcp.server.tools.ToolJarLoader;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenCode;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Verifies the rules of the SecurityManager: server code is a pass-through
 * (sandbox/US-000005) and tool code has no network access (sandbox/US-000006).
 * <p>
 * The tools are compiled at test time into jars of their own and loaded as the server does,
 * so they are tool code; the test itself is server code. Needs
 * {@code -Djava.security.manager=allow}, which Maven Surefire sets.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class SandboxSecurityManagerTest {

    private static final String PORT = "uzzo.test.port";
    private static final String URL = "uzzo.test.url";

    @TempDir
    Path tools;

    private HttpServer service;
    private final AtomicInteger requests = new AtomicInteger();
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger managerLog = (Logger) LoggerFactory.getLogger(SandboxSecurityManager.class);

    @BeforeEach
    void install() throws IOException {
        log.start();
        managerLog.addAppender(log);
        new SandboxInstaller().install();

        // a service on this machine, started by server code: it must receive nothing from tools
        service = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        service.createContext("/", exchange -> {
            requests.incrementAndGet();
            byte[] body = "203.0.113.7".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        service.start();
        System.setProperty(PORT, String.valueOf(service.getAddress().getPort()));
        System.setProperty(URL, "http://localhost:" + service.getAddress().getPort() + "/");
    }

    @AfterEach
    void uninstall() {
        managerLog.detachAppender(log);
        service.stop(0);
        System.clearProperty(PORT);
        System.clearProperty(URL);
        System.setSecurityManager(null);
    }

    // ------------------------------------------------ server code (US-000005)

    @Test
    void server_code_listens_connects_resolves_reads_files_and_may_exit() throws Exception {
        Path file = tools.resolve("server.txt");
        Files.writeString(file, "server file");

        try (ServerSocket listener = new ServerSocket(0);
             Socket client = new Socket("localhost", listener.getLocalPort())) {
            then(client.isConnected()).isTrue();
        }
        then(Files.readString(file)).isEqualTo("server file");
        thenCode(() -> System.getSecurityManager().checkExit(0)).doesNotThrowAnyException();
    }

    @Test
    void class_outside_the_tools_directory_may_open_a_connection() throws Exception {
        // a server-classpath class, called the same way a tool would be
        then(new Connector().connect(service.getAddress().getPort())).isEqualTo("connected");
    }

    // ----------------------------------------------- tool code (US-000006)

    @Test
    void tool_cannot_open_a_connection() throws Exception {
        ToolCallback tool = tool("ConnectTool", """
            try (java.net.Socket s = new java.net.Socket("localhost", Integer.getInteger("uzzo.test.port"))) {
                return "connected";
            }
            """);

        thenThrownBy(() -> tool.call("{}")).hasRootCauseInstanceOf(SecurityException.class);
    }

    @Test
    void tool_cannot_reach_the_network_through_the_jdk_http_client_and_the_service_receives_nothing() throws Exception {
        ToolCallback tool = tool("HttpTool", """
            return java.net.http.HttpClient.newHttpClient()
                .send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(System.getProperty("uzzo.test.url"))).build(),
                      java.net.http.HttpResponse.BodyHandlers.ofString())
                .body();
            """);

        thenThrownBy(() -> tool.call("{}")).hasRootCauseInstanceOf(SecurityException.class);
        then(requests.get()).isZero();
    }

    @Test
    void tool_cannot_open_a_listening_socket() throws Exception {
        ToolCallback tool = tool("ListenTool", """
            try (java.net.ServerSocket s = new java.net.ServerSocket(0)) {
                return "listening";
            }
            """);

        thenThrownBy(() -> tool.call("{}")).hasRootCauseInstanceOf(SecurityException.class);
    }

    @Test
    void tool_cannot_resolve_names() throws Exception {
        ToolCallback tool = tool("ResolveTool", "return java.net.InetAddress.getByName(\"localhost\").toString();");

        thenThrownBy(() -> tool.call("{}")).hasRootCauseInstanceOf(SecurityException.class);
    }

    @Test
    void tool_cannot_reach_the_network_from_a_thread_it_starts() throws Exception {
        ToolCallback tool = tool("ThreadTool", """
            String[] result = {"none"};
            Thread thread = new Thread(() -> {
                try (java.net.Socket s = new java.net.Socket("localhost", Integer.getInteger("uzzo.test.port"))) {
                    result[0] = "connected";
                } catch (Throwable e) {
                    result[0] = e.getClass().getSimpleName();
                }
            });
            thread.start();
            thread.join();
            return result[0];
            """);

        then(tool.call("{}")).isEqualTo("SecurityException");
    }

    @Test
    void harmless_tool_keeps_working() throws Exception {
        ToolCallback tool = tool("HarmlessTool", "return String.valueOf(6 * 7) + System.getProperty(\"user.dir\").isEmpty();");

        then(tool.call("{}")).isEqualTo("42false");
    }

    // ------------------------------------------- logging of denials (US-000008)

    @Test
    void denied_connection_is_logged_at_warn_with_the_permission_and_the_jar() throws Exception {
        ToolCallback tool = tool("LoggedConnectTool", """
            try (java.net.Socket s = new java.net.Socket("localhost", Integer.getInteger("uzzo.test.port"))) {
                return "connected";
            }
            """);

        thenThrownBy(() -> tool.call("{}")).hasRootCauseInstanceOf(SecurityException.class);

        then(log.list).isNotEmpty().allSatisfy(event -> {
            then(event.getLevel()).isEqualTo(Level.WARN);
            then(event.getFormattedMessage()).contains("SocketPermission").contains("LoggedConnectTool.jar");
        });
    }

    @Test
    void the_exception_does_not_hold_the_logged_details() throws Exception {
        ToolCallback tool = tool("QuietTool", """
            try (java.net.Socket s = new java.net.Socket("localhost", Integer.getInteger("uzzo.test.port"))) {
                return "connected";
            }
            """);

        thenThrownBy(() -> tool.call("{}"))
            .hasRootCauseInstanceOf(SecurityException.class)
            .rootCause().message().doesNotContain("SocketPermission").doesNotContain("QuietTool.jar");
    }

    @Test
    void server_operations_and_allowed_tool_operations_are_not_logged() throws Exception {
        try (ServerSocket listener = new ServerSocket(0);
             Socket client = new Socket("localhost", listener.getLocalPort())) {
            then(client.isConnected()).isTrue();
        }
        then(tool("QuietHarmlessTool", "return \"fine\";").call("{}")).isEqualTo("fine");

        then(log.list).isEmpty();
    }

    // --------------------------------------------------------------- helpers

    /** Builds a tool jar with one parameterless tool whose body is {@code body}, and loads it. */
    private ToolCallback tool(String name, String body) throws IOException {
        String source = "import dev.langchain4j.agent.tool.Tool;\n"
            + "public class " + name + " {\n"
            + "    @Tool(name = \"" + name + "\", value = \"test tool\")\n"
            + "    public String run() throws Exception {\n" + body + "\n    }\n"
            + "}\n";
        TestToolJars.create(tools, name + ".jar", name, source);

        return new ToolJarLoader(tools).load().stream()
            .filter(callback -> callback.getToolDefinition().name().equals(name))
            .findFirst()
            .orElseThrow();
    }

    /** Server code that connects, as a tool would. */
    private static final class Connector {
        String connect(int port) throws IOException {
            try (Socket socket = new Socket("localhost", port)) {
                return "connected";
            }
        }
    }
}
