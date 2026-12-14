package ste.uzzo.mcp.server.tools;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ste.uzzo.mcp.server.approval.AgentApprover;
import ste.uzzo.mcp.server.approval.Decision;
import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.approval.GrantRequest;
import ste.uzzo.mcp.server.sandbox.Grant;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;

/**
 * Registers an agent in an MCP session and asks the person for its grants (tools/US-000026).
 * The tool of the server and, later, the HTTP request of the client use this same class, so
 * they validate, ask and answer in the same way.
 * <p>
 * Nothing is persisted: the registration ends with the session.
 */
public final class AgentRegistration {

    /** The agent of a session: its name, id and the base directory of its project. */
    public record Agent(String name, String id, Path baseDirectory) {
    }

    /** What happened to one requested grant. */
    public record GrantResult(String grant, boolean accepted, String lifetime, Instant expiresAt) {
    }

    public record Result(String agentId, List<GrantResult> grants) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(AgentRegistration.class);

    private final AgentApprover approver;
    private final GrantStore grants;
    private final Map<String, Agent> agents = new ConcurrentHashMap<>();
    private final java.util.List<java.util.function.Consumer<String>> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public AgentRegistration(AgentApprover approver, GrantStore grants, SessionRegistry sessions) {
        this.approver = approver;
        this.grants = grants;
        sessions.onEnd(agents::remove);
    }

    /** Called with the session id after each registration (the first and the later ones, whatever the answer). */
    public void onRegistered(java.util.function.Consumer<String> listener) {
        listeners.add(listener);
    }

    /** The agent registered in the session, if any. */
    public java.util.Optional<Agent> agent(String sessionId) {
        return java.util.Optional.ofNullable(sessionId == null ? null : agents.get(sessionId));
    }

    /**
     * @throws IllegalArgumentException when the session, the agent or a grant is not valid; the
     *         person is not asked and nothing changes
     */
    public Result register(String sessionId, String name, String id, String basedir, List<String> requested) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("An agent can register only in an MCP session");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("The agent name is required");
        }
        String agentId = validId(id);
        Path base = validBase(basedir);
        List<String> wanted = requested == null ? List.of() : List.copyOf(requested);
        for (String grant : wanted) {
            String problem = GrantSyntax.problem(grant);
            if (problem != null) {
                throw new IllegalArgumentException(problem);
            }
        }

        Decisions decisions = wanted.isEmpty() ? null : approver.decide(new GrantRequest(name, agentId, wanted));

        synchronized (this) { // the new registration replaces the previous one, whatever the answer
            grants.revoke(sessionId);
            agents.put(sessionId, new Agent(name, agentId, base));
            List<GrantResult> results = new ArrayList<>();
            for (int i = 0; i < wanted.size(); i++) {
                String grant = wanted.get(i);
                Decision decision = decisions.get(i);
                if (decision.granted()) {
                    Grant added = grants.add(sessionId, grant, decision.lifetime(), decision.duration());
                    results.add(new GrantResult(grant, true, added.lifetime().name(), added.expiresAt()));
                } else {
                    results.add(new GrantResult(grant, false, null, null));
                }
            }
            log(sessionId, agents.get(sessionId), results);
            listeners.forEach(listener -> listener.accept(sessionId));
            return new Result(agentId, results);
        }
    }

    private static void log(String sessionId, Agent agent, List<GrantResult> results) {
        LOG.info("Agent '{}' ({}) registered in session {} with base directory {}; {} grant(s) requested",
            agent.name(), agent.id(), sessionId, agent.baseDirectory(), results.size());
        for (GrantResult result : results) {
            if (result.accepted()) {
                LOG.info("Session {}: grant {} accepted, lifetime {}{}", sessionId, result.grant(), result.lifetime(),
                    result.expiresAt() == null ? "" : ", expires at " + result.expiresAt());
            } else {
                LOG.info("Session {}: grant {} refused", sessionId, result.grant());
            }
        }
    }

    private static String validId(String id) {
        try {
            return UUID.fromString(id).toString();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("The agent id must be a UUID: '" + id + "'");
        }
    }

    private static Path validBase(String basedir) {
        try {
            Path base = basedir == null ? null : Path.of(basedir);
            if (base != null && base.isAbsolute()) {
                return base;
            }
        } catch (InvalidPathException e) {
            // reported below
        }
        throw new IllegalArgumentException("The base directory must be an absolute path: '" + basedir + "'");
    }
}
