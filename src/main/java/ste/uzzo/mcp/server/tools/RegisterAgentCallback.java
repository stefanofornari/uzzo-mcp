package ste.uzzo.mcp.server.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.util.json.JsonParser;

/**
 * The tool {@code RegisterAgent} (tools/US-000026): a tool of the server, not of a tool jar,
 * so it is not sandboxed. A refusal of the person is a result, not an error; an invalid
 * request is an error that names what is wrong.
 */
final class RegisterAgentCallback implements ToolCallback {

    static final String NAME = "RegisterAgent";

    private static final String SCHEMA = """
        {"type":"object","properties":{
          "name":{"type":"string","description":"Name of the agent, for example UzzoCoder"},
          "id":{"type":"string","description":"Id of the agent, a UUID"},
          "basedir":{"type":"string","description":"Absolute path of the base directory of the agent's project"},
          "grants":{"type":"array","items":{"type":"string"},
            "description":"Requested grants: fs:r:<dir>, fs:rw:<dir>, http:<r|w|rw>:/, https:<r|w|rw>:/, userinfo:r:/ or process:e:mvn (Maven builds)"}
        },"required":["name","id","basedir","grants"],"additionalProperties":false}""";

    private final AgentRegistration registration;
    private final ToolDefinition definition = ToolDefinition.builder()
        .name(NAME)
        .description("Registers the agent in this session and asks the person at the server to accept the grants it needs. "
            + "Returns, for each grant, whether it was accepted and for how long.")
        .inputSchema(SCHEMA)
        .build();

    RegisterAgentCallback(AgentRegistration registration) {
        this.registration = registration;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definition;
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public String call(String toolInput, ToolContext toolContext) {
        Map<String, Object> input = JsonParser.fromJson(toolInput, Map.class);
        List<String> grants = new ArrayList<>();
        if (input.get("grants") instanceof List<?> list) {
            list.forEach(item -> grants.add(item == null ? null : item.toString()));
        } else if (input.get("grants") != null) {
            throw new IllegalArgumentException("The grants must be a list of strings");
        }
        AgentRegistration.Result result = registration.register(sessionId(toolContext),
            text(input, "name"), text(input, "id"), text(input, "basedir"), grants);
        return JsonParser.toJson(result);
    }

    private static String text(Map<String, Object> input, String key) {
        Object value = input.get(key);
        return value == null ? null : value.toString();
    }

    private static String sessionId(ToolContext toolContext) {
        if (toolContext == null) {
            return null;
        }
        return McpToolUtils.getMcpExchange(toolContext).map(McpSyncServerExchange::sessionId).orElse(null);
    }
}
