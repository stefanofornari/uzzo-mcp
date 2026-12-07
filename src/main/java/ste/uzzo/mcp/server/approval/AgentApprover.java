package ste.uzzo.mcp.server.approval;

/**
 * Decides on what an agent asks for (server/US-000027). The server asks through this interface so
 * that other ways to decide can be added; the dialog ({@link SwingAgentApprover}) is the only one.
 */
public interface AgentApprover {

    /** Blocks until the request is decided. Never throws because the answer is no: that is {@link Decision#denied()}. */
    Decisions decide(GrantRequest request);
}
