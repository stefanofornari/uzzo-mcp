package com.uzzomcp.server.sandbox;

/** How long a grant lasts. There is no lifetime without a limit (sandbox/US-000023). */
public enum Lifetime {
    /** The first tool call that uses the grant; ends when that call ends. */
    CALL,
    /** Ends when the MCP session of the agent ends. */
    SESSION,
    /** Ends a given time after it was accepted: 10 minutes by default, at most 24 hours. */
    DURATION
}
