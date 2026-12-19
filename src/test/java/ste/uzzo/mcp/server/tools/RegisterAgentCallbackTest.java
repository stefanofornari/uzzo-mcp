package ste.uzzo.mcp.server.tools;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;

import ste.uzzo.mcp.server.approval.Decision;
import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** The tool RegisterAgent as an MCP client calls it (tools/US-000026). */
class RegisterAgentCallbackTest {

    private final SessionRegistry sessions = new SessionRegistry(Clock.systemUTC(), Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(Clock.systemUTC(), sessions);
    private Decision answer = Decision.granted(Lifetime.SESSION);
    private final RegisterAgentCallback tool =
        new RegisterAgentCallback(new AgentRegistration(request -> Decisions.all(request, answer), grants, sessions));

    private static ToolContext session(String sessionId) {
        McpSyncServerExchange exchange = org.mockito.Mockito.mock(McpSyncServerExchange.class);
        org.mockito.Mockito.when(exchange.sessionId()).thenReturn(sessionId);
        return new ToolContext(Map.of(McpToolUtils.TOOL_CONTEXT_MCP_EXCHANGE_KEY, exchange));
    }

    private static String input(String grants) {
        return "{\"name\":\"UzzoCoder\",\"id\":\"7a84b3ea-eddb-11f1-ae82-976b6c1f3868\","
            + "\"basedir\":\"/home/ste/projects/viber\",\"grants\":" + grants + "}";
    }

    @Test
    void the_result_says_what_was_accepted() {
        sessions.touch("S1");
        String result = tool.call(input("[\"fs:rw:/home/ste/projects/viber\",\"https:r:/\",\"userinfo:r:/\"]"), session("S1"));

        then(result).contains("\"accepted\":true").contains("SESSION").contains("https:r:/").contains("userinfo:r:/");
    }

    @Test
    void an_invalid_userinfo_grant_is_an_error_naming_it() {
        sessions.touch("S1");

        thenThrownBy(() -> tool.call(input("[\"userinfo:rw:/\"]"), session("S1")))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("userinfo:rw:/");
    }

    @Test
    void a_denial_is_a_result() {
        answer = Decision.denied();
        sessions.touch("S1");

        then(tool.call(input("[\"https:r:/\"]"), session("S1"))).contains("\"accepted\":false");
    }

    @Test
    void a_malformed_grant_is_an_error_naming_it() {
        sessions.touch("S1");

        thenThrownBy(() -> tool.call(input("[\"fs:rw\"]"), session("S1")))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("fs:rw");
    }

    @Test
    void the_tool_is_described_for_the_client() {
        then(tool.getToolDefinition().name()).isEqualTo("RegisterAgent");
        then(tool.getToolDefinition().inputSchema()).contains("basedir").contains("grants");
    }
}
