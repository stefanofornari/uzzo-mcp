package ste.uzzo.mcp.server.sandbox;

/**
 * Asks the person whether a tool call may use a grant whose lifetime is {@link Lifetime#ASK}
 * (sandbox/US-000034). It is called on the thread of the tool, which waits for the answer; the
 * answer is remembered by the sandbox until the call ends.
 */
public interface ToolAccessApprover {

    /** @return true if the person allows the call to use the grant; false for deny or when no one can be asked */
    boolean allow(CallContext call, String resource);
}
