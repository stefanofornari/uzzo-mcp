package ste.uzzo.mcp.server.sandbox;

/**
 * Where the {@link SandboxSecurityManager} finds the grants of the running server.
 * <p>
 * The manager is JVM-wide and is installed before Spring starts, so it cannot be given the
 * {@link GrantStore} as a bean. The server publishes the store here when it is created. Until
 * then (and after {@link #clear()}) nothing is granted: tools stay fully denied.
 */
public final class ActiveGrants {

    private static volatile GrantStore store;
    private static volatile ToolAccessApprover approver;

    private ActiveGrants() {
    }

    public static void use(GrantStore grants) {
        store = grants;
    }

    /** Who is asked when a tool uses an ASK grant; with none, such a grant allows nothing. */
    public static void useApprover(ToolAccessApprover toolAccessApprover) {
        approver = toolAccessApprover;
    }

    /**
     * The folders no grant opens to a tool (sandbox/US-000038).
     *
     * @param installation the working directory of the server at startup
     * @param tools        the tools directory, wherever it is
     */
    public static void protect(java.nio.file.Path installation, java.nio.file.Path tools) {
        ProtectedPaths.use(installation, tools);
    }

    public static void clear() {
        store = null;
        approver = null;
        ProtectedPaths.clear();
    }

    static ToolAccessApprover approver() {
        return approver;
    }

    static GrantStore get() {
        return store;
    }
}
