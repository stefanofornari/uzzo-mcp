package ste.uzzo.mcp.server.sandbox;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import ste.uzzo.mcp.server.tools.TestToolJars;
import ste.uzzo.mcp.server.tools.ToolJarLoader;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;

/** Builds tools for the sandbox tests: tool code that is compiled, packed and loaded as the server does it. */
final class SandboxTools {

    private SandboxTools() {
    }

    /** A tool jar with one parameterless tool named {@code name} whose body is {@code body}, loaded from {@code tools}. */
    static ToolCallback tool(Path tools, String name, String body) throws IOException {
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

    /** The tool context Spring AI MCP gives a tool called from the MCP session {@code sessionId}. */
    static ToolContext session(String sessionId) {
        McpSyncServerExchange exchange = org.mockito.Mockito.mock(McpSyncServerExchange.class);
        org.mockito.Mockito.when(exchange.sessionId()).thenReturn(sessionId);
        return new ToolContext(Map.of(McpToolUtils.TOOL_CONTEXT_MCP_EXCHANGE_KEY, exchange));
    }
}
