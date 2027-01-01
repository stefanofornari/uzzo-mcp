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
    private static volatile ToolGrants toolGrants;
    private static volatile MavenExecutables mavenExecutables;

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

    /** What the administrator approved for each tool (sandbox/US-000040); until published, nothing. */
    public static void useToolGrants(ToolGrants grants) {
        toolGrants = grants;
    }

    /** Which executables are the Maven of a session (sandbox/US-000054); until published, none. */
    public static void useMavenExecutables(MavenExecutables executables) {
        mavenExecutables = executables;
    }

    public static void clear() {
        mavenExecutables = null;
        toolGrants = null;
        store = null;
        approver = null;
        ProtectedPaths.clear();
    }

    static ToolAccessApprover approver() {
        return approver;
    }

    static ToolGrants toolGrants() {
        return toolGrants;
    }

    static MavenExecutables mavenExecutables() {
        return mavenExecutables;
    }

    static GrantStore get() {
        return store;
    }
}
