package com.uzzomcp.server.sandbox;

import java.util.Optional;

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
    private final CallContext previous;
    private volatile boolean ended;

    private CallContext(String sessionId, String agentId, String callId, CallContext previous) {
        this.sessionId = sessionId;
        this.agentId = agentId;
        this.callId = callId;
        this.previous = previous;
    }

    /** Starts the context of a call on the current thread; close it when the call ends. */
    public static CallContext begin(String sessionId, String agentId, String callId) {
        CallContext context = new CallContext(sessionId, agentId, callId, CURRENT.get());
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
