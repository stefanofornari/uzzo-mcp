package ste.uzzo.mcp.server.sandbox;

/** How long a grant lasts. There is no lifetime without a limit (sandbox/US-000023). */
public enum Lifetime {
    /**
     * Ask every time: the grant is kept for the session but allows nothing by itself; the person
     * is asked each time a tool call uses it (sandbox/US-000034).
     */
    ASK,
    /** Ends when the MCP session of the agent ends. */
    SESSION,
    /** Ends a given time after it was accepted: 10 minutes by default, at most 24 hours. */
    DURATION
}
