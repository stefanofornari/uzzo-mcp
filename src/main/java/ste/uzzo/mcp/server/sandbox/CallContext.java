package ste.uzzo.mcp.server.sandbox;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who a restricted operation belongs to: the MCP session, the agent registered in it (if
 * any) and the tool call (sandbox/US-000022).
 * <p>
 * The server begins a context when a tool call starts and closes it when the call ends.
 * Threads started during the call inherit it, so what they do is checked as part of the
 * call. A thread that outlives the call keeps a context that is no longer {@linkplain
 * #isActive() active}. The context never tells tool code from server code: that stays the
 * class loader.
 */
public final class CallContext implements AutoCloseable {

    private static final InheritableThreadLocal<CallContext> CURRENT = new InheritableThreadLocal<>();

    private final String sessionId;
    private final String agentId;
    private final String callId;
    private final String agentName;
    private final String toolName;
    /** The arguments of the call as the client sent them (JSON), for the audit of what it ran; null if unknown. */
    private final String arguments;
    private final CallContext previous;
    /** What the person answered for this call, by grant (sandbox/US-000034). */
    private final ConcurrentHashMap<String, CompletableFuture<Boolean>> answers = new ConcurrentHashMap<>();
    private volatile boolean ended;

    private CallContext(String sessionId, String agentId, String callId, String agentName, String toolName,
            String arguments, CallContext previous) {
        this.arguments = arguments;
        this.sessionId = sessionId;
        this.agentId = agentId;
        this.callId = callId;
        this.agentName = agentName;
        this.toolName = toolName;
        this.previous = previous;
    }

    /** Starts the context of a call on the current thread; close it when the call ends. */
    public static CallContext begin(String sessionId, String agentId, String callId) {
        return begin(sessionId, agentId, callId, null, null);
    }

    /**
     * Starts the context of a call, with the name of the agent and of the tool, for the questions
     * the person is asked during the call (sandbox/US-000034).
     */
    public static CallContext begin(String sessionId, String agentId, String callId, String agentName, String toolName) {
        return begin(sessionId, agentId, callId, agentName, toolName, null);
    }

    /** Starts the context of a call, also with its arguments, for the warning of a Maven build (server/US-000056). */
    public static CallContext begin(String sessionId, String agentId, String callId, String agentName, String toolName,
            String arguments) {
        CallContext context = new CallContext(sessionId, agentId, callId, agentName, toolName, arguments, CURRENT.get());
        CURRENT.set(context);
        return context;
    }

    /** The context of the call the current thread belongs to; empty when there is none. */
    public static Optional<CallContext> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    /** The MCP session id, or null when the call did not come through a session. */
    public String sessionId() {
        return sessionId;
    }

    /** The id of the agent registered in the session, or null when there is none. */
    public String agentId() {
        return agentId;
    }

    public String callId() {
        return callId;
    }

    /** The name of the agent registered in the session, or null. */
    /** The arguments of the call as the client sent them (JSON); null if unknown. */
    public String arguments() {
        return arguments;
    }

    public String agentName() {
        return agentName;
    }

    /** The name of the tool being called, or null. */
    public String toolName() {
        return toolName;
    }

    ConcurrentHashMap<String, CompletableFuture<Boolean>> answers() {
        return answers;
    }

    /** False once the call has ended: grants limited to the call no longer apply. */
    public boolean isActive() {
        return !ended;
    }

    @Override
    public void close() {
        ended = true;
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
