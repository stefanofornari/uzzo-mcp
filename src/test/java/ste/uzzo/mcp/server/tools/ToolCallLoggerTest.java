package ste.uzzo.mcp.server.tools;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import java.util.ArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Every tool call is logged at INFO with its status and, when it did not succeed, its reason
 * (server/US-000020); the exception handed on is safe for the client (transport/US-000007).
 */
class ToolCallLoggerTest {

    private static final String DENIAL = "Denied (\\\"java.net.SocketPermission\\\" \\\"localhost:80\\\" \\\"connect,resolve\\\")";

    @TempDir
    Path tools;

    private final List<LogRecord> log = new ArrayList<>();
    private final Handler handler = new Handler() {
        @Override public void publish(LogRecord record) { log.add(record); }
        @Override public void flush() { }
        @Override public void close() { }
    };
    // held by the test: JUL keeps loggers weakly
    private final Logger logger = Logger.getLogger(ToolCallLogger.class.getName());

    @BeforeEach
    void capture() throws IOException {
        logger.addHandler(handler);

        TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);
        TestToolJars.create(tools, "denied.jar", "DeniedTool", tool("DeniedTool", "Denied",
            "throw new SecurityException(\"" + DENIAL + "\");"));
        TestToolJars.create(tools, "wrapped.jar", "WrappedTool", tool("WrappedTool", "Wrapped",
            "throw new IllegalStateException(\"cannot read\", new SecurityException(\"" + DENIAL + "\"));"));
        TestToolJars.create(tools, "boom.jar", "BoomTool", tool("BoomTool", "Boom",
            "throw new IllegalArgumentException(\"boom\\nsecond line\");"));
    }

    @AfterEach
    void release() {
        logger.removeHandler(handler);
    }

    @Test
    void successful_call_is_logged_when_it_starts_and_when_it_ends_with_status_ok() {
        tool("Echo").call("{}");

        then(messages()).hasSize(2);
        then(messages().get(0)).isEqualTo("Tool call started: Echo");
        then(messages().get(1)).startsWith("Tool call finished: Echo status=OK duration=").endsWith("ms");
        then(log).allSatisfy(event -> then(event.getLevel()).isEqualTo(Level.INFO));
    }

    @Test
    void denied_call_is_logged_with_status_denied_and_the_denied_permission_as_reason() {
        thenThrownBy(() -> tool("Denied").call("{}")).isInstanceOf(IllegalStateException.class);

        then(messages().get(1)).contains("Tool call finished: Denied status=DENIED")
            .contains("reason=Denied (\"java.net.SocketPermission\" \"localhost:80\"");
    }

    @Test
    void denial_wrapped_by_the_tool_is_still_a_denial() {
        thenThrownBy(() -> tool("Wrapped").call("{}")).isInstanceOf(IllegalStateException.class);

        then(messages().get(1)).contains("status=DENIED").contains("SocketPermission");
    }

    @Test
    void failed_call_is_logged_with_status_failed_and_exception_class_and_message_as_reason() {
        thenThrownBy(() -> tool("Boom").call("{}")).isInstanceOf(IllegalStateException.class);

        then(messages().get(1)).contains("Tool call finished: Boom status=FAILED")
            .contains("reason=java.lang.IllegalArgumentException: boom second line");
    }

    @Test
    void no_entry_holds_a_stack_trace() {
        thenThrownBy(() -> tool("Denied").call("{}")).isInstanceOf(IllegalStateException.class);
        thenThrownBy(() -> tool("Boom").call("{}")).isInstanceOf(IllegalStateException.class);

        then(log).allSatisfy(event -> {
            then(event.getThrown()).isNull();
            then(event.getMessage()).doesNotContain("\tat ").doesNotContain("\n");
        });
    }

    @Test
    void the_stack_trace_of_a_denial_or_a_failure_is_logged_at_debug_on_its_own_entry() {
        logger.setLevel(Level.FINE);
        try {
            thenThrownBy(() -> tool("Denied").call("{}")).isInstanceOf(IllegalStateException.class);
            thenThrownBy(() -> tool("Boom").call("{}")).isInstanceOf(IllegalStateException.class);
        } finally {
            logger.setLevel(null);
        }

        List<LogRecord> traces = log.stream().filter(event -> event.getThrown() != null).toList();
        then(traces).hasSize(2);
        then(traces).allSatisfy(event -> then(event.getLevel()).isEqualTo(Level.FINE));
        then(traces.get(0).getMessage()).contains("Tool call denied");
        then(traces.get(0).getThrown()).hasMessageContaining("SocketPermission");
        then(traces.get(1).getMessage()).contains("Tool call failed");
    }

    @Test
    void exception_for_the_client_gives_the_reason_on_one_line_and_keeps_the_cause_for_the_server() {
        thenThrownBy(() -> tool("Denied").call("{}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageStartingWith("Tool Denied: execution denied by the server's security policy: ")
            .hasMessageContaining("SocketPermission")
            .hasRootCauseInstanceOf(SecurityException.class);
        thenThrownBy(() -> tool("Boom").call("{}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool Boom: execution failed: boom second line");
    }

    @Test
    void calls_one_after_the_other_each_have_their_own_pair_of_entries() {
        tool("Echo").call("{}");
        thenThrownBy(() -> tool("Denied").call("{}")).isInstanceOf(IllegalStateException.class);
        thenThrownBy(() -> tool("Boom").call("{}")).isInstanceOf(IllegalStateException.class);

        then(messages()).hasSize(6);
        then(messages().get(0)).isEqualTo("Tool call started: Echo");
        then(messages().get(1)).contains("Echo status=OK");
        then(messages().get(2)).isEqualTo("Tool call started: Denied");
        then(messages().get(3)).contains("Denied status=DENIED");
        then(messages().get(4)).isEqualTo("Tool call started: Boom");
        then(messages().get(5)).contains("Boom status=FAILED");
    }

    @Test
    void successful_call_has_no_reason() {
        tool("Echo").call("{}");

        then(messages().get(1)).doesNotContain("reason=");
    }

    // --------------------------------------------------------------- helpers

    private List<String> messages() {
        return log.stream().map(LogRecord::getMessage).toList();
    }

    private ToolCallback tool(String name) {
        return new ToolJarLoader(tools).load().stream()
            .filter(callback -> callback.getToolDefinition().name().equals(name))
            .findFirst()
            .orElseThrow();
    }

    private static String tool(String className, String toolName, String body) {
        return "import dev.langchain4j.agent.tool.Tool;\n"
            + "public class " + className + " {\n"
            + "    @Tool(name = \"" + toolName + "\", value = \"test tool\")\n"
            + "    public String run() { " + body + " }\n"
            + "}\n";
    }
}
