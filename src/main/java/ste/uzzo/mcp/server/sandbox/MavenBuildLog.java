package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;

/**
 * The warning written when a Maven build starts (server/US-000056): one WARN line, before the process is
 * started, with the agent, the session, the base directory and the arguments. It is written only when the
 * sandbox lets the build start, so a denied call logs its denial (sandbox/US-000054) and no warning.
 */
final class MavenBuildLog {

    private static final Logger LOG = LoggerFactory.getLogger(MavenBuildLog.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private MavenBuildLog() {
    }

    static void started(CallContext call, String executable) {
        MavenExecutables executables = ActiveGrants.mavenExecutables();
        Object base = executables == null ? null
            : executables.baseDirectory().apply(call.sessionId()).map(Path::toString).orElse(null);
        LOG.warn("Maven build started outside the sandbox: agent '{}' ({}) session {} base directory {} executable {} arguments [{}]",
            oneLine(call.agentName()), call.agentId(), call.sessionId(), base, executable, oneLine(arguments(call.arguments())));
    }

    /** The {@code arguments} of the call, separated by spaces; what the client sent if it cannot be read. */
    static String arguments(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        try {
            JsonNode list = JSON.readTree(input).get("arguments");
            if (list == null || list.isNull()) {
                return "";
            }
            if (!list.isArray()) {
                return list.asText();
            }
            List<String> values = new ArrayList<>();
            list.forEach(value -> values.add(value.asText()));
            return String.join(" ", values);
        } catch (Exception e) { // an input the tool would refuse anyway: log it as it came
            return input;
        }
    }

    private static String oneLine(String text) {
        return text == null ? null : text.replaceAll("[\\r\\n]+", " ");
    }
}
