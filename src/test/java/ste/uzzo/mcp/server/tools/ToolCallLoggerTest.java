package ste.uzzo.mcp.server.tools;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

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
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Every tool call is logged at INFO with its status and, when it did not succeed, its reason
 * (server/US-000020); the exception handed on is safe for the client (transport/US-000007).
 */
class ToolCallLoggerTest {

    private static final String DENIAL = "Denied (\\\"java.net.SocketPermission\\\" \\\"localhost:80\\\" \\\"connect,resolve\\\")";

    @TempDir
    Path tools;

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(ToolCallLogger.class);

    @BeforeEach
    void capture() throws IOException {
        log.start();
        logger.addAppender(log);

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
        logger.detachAppender(log);
    }

    @Test
    void successful_call_is_logged_when_it_starts_and_when_it_ends_with_status_ok() {
        tool("Echo").call("{}");

        then(messages()).hasSize(2);
        then(messages().get(0)).isEqualTo("Tool call started: Echo");
        then(messages().get(1)).startsWith("Tool call finished: Echo status=OK duration=").endsWith("ms");
        then(log.list).allSatisfy(event -> then(event.getLevel()).isEqualTo(Level.INFO));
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

        then(log.list).allSatisfy(event -> {
            then(event.getThrowableProxy()).isNull();
            then(event.getFormattedMessage()).doesNotContain("\tat ").doesNotContain("\n");
        });
    }

    @Test
    void exception_for_the_client_is_generic_and_keeps_the_cause_for_the_server() {
        thenThrownBy(() -> tool("Denied").call("{}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool Denied: execution denied by the server's security policy")
            .hasRootCauseInstanceOf(SecurityException.class);
        thenThrownBy(() -> tool("Boom").call("{}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool Boom: execution failed");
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
        return log.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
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
