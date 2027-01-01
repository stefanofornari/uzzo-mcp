package ste.uzzo.mcp.server.sandbox;

/**
 * The grant to run Maven builds, {@code process:e:mvn} (server/US-000053).
 * <p>
 * Resource {@code process}, mode {@code e} (execute), target {@code mvn}: the only spelling
 * accepted. The person decides it like every other grant of an agent (ask every time, for the
 * session or for a given time). The build runs outside the sandbox with the rights of the server's
 * user (accepted risk, see the server scope), which the dialog warns about.
 */
public final class ProcessGrant {

    /** The only process grant there is. */
    public static final String MAVEN = "process:e:mvn";

    private ProcessGrant() {
    }

    /** Whether a resource is the Maven grant. */
    public static boolean isMaven(String resource) {
        return MAVEN.equals(resource);
    }
}
