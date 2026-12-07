package ste.uzzo.mcp.server.approval;

import java.util.List;

/**
 * What an agent asks for (server/US-000027). The name is untrusted text: it is shown as it is.
 *
 * @param agentName the name the agent gave itself
 * @param agentId   the id the agent gave itself, a UUID
 * @param grants    the requested grants, written {@code resource:mode:target}
 */
public record GrantRequest(String agentName, String agentId, List<String> grants) {

    public GrantRequest {
        grants = List.copyOf(grants);
    }
}
