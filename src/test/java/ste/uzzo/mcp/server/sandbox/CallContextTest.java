package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The sandbox knows the session and the call of every operation of a tool (sandbox/US-000022). */
class CallContextTest {

    private static final String PROBE = "ste.uzzo.mcp.server.sandbox.ContextProbe";

    @TempDir
    Path tools;

    private ExecutorService executor;

    @AfterEach
    void cleanUp() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Test
    void the_context_of_a_call_has_the_session_and_a_call_id() throws Exception {
        ToolCallback tool = SandboxTools.tool(tools, "Who", "return " + PROBE + ".describe();");

        String[] seen = tool.call("{}", sessionContext("S1")).split("\\|");

        then(seen[0]).isEqualTo("S1");
        then(seen[1]).isEqualTo("null"); // no agent can be registered yet (tools/US-000026)
        then(seen[2]).isNotBlank();
        then(seen[3]).isEqualTo("true");
    }

    @Test
    void every_call_has_its_own_call_id() throws Exception {
        ToolCallback tool = SandboxTools.tool(tools, "Who", "return " + PROBE + ".describe();");

        then(tool.call("{}", sessionContext("S1"))).isNotEqualTo(tool.call("{}", sessionContext("S1")));
    }

    @Test
    void threads_started_by_the_tool_inherit_the_context() throws Exception {
        ToolCallback tool = SandboxTools.tool(tools, "Spawn", """
            String[] seen = new String[1];
            Thread t = new Thread(() -> seen[0] = %s.describe());
            t.start();
            t.join();
            return seen[0] + "#" + %s.describe();
            """.formatted(PROBE, PROBE));

        String[] seen = tool.call("{}", sessionContext("S1")).split("#");

        then(seen[0]).isEqualTo(seen[1]);
        then(seen[0]).startsWith("S1|");
    }

    @Test
    void two_sessions_at_the_same_time_do_not_mix() throws Exception {
        ContextProbe.meetWith(2);
        ToolCallback tool = SandboxTools.tool(tools, "Meet", PROBE + ".meet(); return " + PROBE + ".describe();");
        executor = Executors.newFixedThreadPool(2);

        CompletableFuture<String> one = CompletableFuture.supplyAsync(() -> tool.call("{}", sessionContext("S1")), executor);
        CompletableFuture<String> two = CompletableFuture.supplyAsync(() -> tool.call("{}", sessionContext("S2")), executor);

        then(one.get()).startsWith("S1|");
        then(two.get()).startsWith("S2|");
    }

    @Test
    void outside_a_call_there_is_no_context() throws Exception {
        ToolCallback tool = SandboxTools.tool(tools, "Who", "return " + PROBE + ".describe();");

        then(CallContext.current()).isEmpty();
        then(ContextProbe.describe()).isEqualTo("none");
        then(tool.getToolDefinition().name()).isEqualTo("Who");
    }

    @Test
    void the_context_is_cleared_when_the_call_ends_also_on_a_reused_thread() throws Exception {
        ToolCallback tool = SandboxTools.tool(tools, "Who", "return " + PROBE + ".describe();");
        executor = Executors.newSingleThreadExecutor();

        String first = executor.submit(() -> tool.call("{}", sessionContext("S1"))).get();
        String afterFirst = executor.submit(ContextProbe::describe).get();
        String second = executor.submit(() -> tool.call("{}", sessionContext("S2"))).get();

        then(first).startsWith("S1|");
        then(afterFirst).isEqualTo("none");
        then(second).startsWith("S2|");
    }

    @Test
    void a_thread_that_outlives_its_call_sees_an_ended_call() throws Exception {
        ToolCallback tool = SandboxTools.tool(tools, "Late", """
            Thread t = new Thread(() -> {
                try { %s.holdUntilReleased(); } catch (Exception e) { return; }
                %s.recordLate();
            });
            t.start();
            return "started";
            """.formatted(PROBE, PROBE));

        ContextProbe.reset();
        tool.call("{}", sessionContext("S1"));
        ContextProbe.release();

        then(ContextProbe.awaitLate()).startsWith("S1|").endsWith("|false");
    }

    private static ToolContext sessionContext(String sessionId) {
        McpSyncServerExchange exchange = mock(McpSyncServerExchange.class);
        when(exchange.sessionId()).thenReturn(sessionId);
        return new ToolContext(Map.of(McpToolUtils.TOOL_CONTEXT_MCP_EXCHANGE_KEY, exchange));
    }

    @Test
    void the_context_can_carry_the_agent_and_the_tool_name() {
        try (CallContext call = CallContext.begin("S1", "id", "c1", "UzzoCoder", "WebFetch")) {
            then(call.agentName()).isEqualTo("UzzoCoder");
            then(call.toolName()).isEqualTo("WebFetch");
        }
        try (CallContext call = CallContext.begin("S1", null, "c2")) {
            then(call.agentName()).isNull();
            then(call.toolName()).isNull();
        }
    }
}
