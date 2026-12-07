package ste.uzzo.mcp.server.sandbox;

import java.security.AccessControlContext;
import java.security.AccessControlException;
import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.ProtectionDomain;

/**
 * Lets the {@link SandboxSecurityManager} ask whether an {@link AccessControlContext} holds tool
 * code. The JDK checks some permissions in the context captured when a request was made, not on
 * the stack of the thread that checks: the {@code HttpClient} does so for every request and every
 * redirect, in a thread of its own (sandbox/US-000025). The context does not list its domains, but it can
 * be asked for a permission that only tool domains lack.
 * <p>
 * This policy grants everything to every domain but the tool jars' (the manager is what decides),
 * so a check of {@link #TOOL_MARKER} fails exactly when the context holds tool code.
 */
@SuppressWarnings("removal") // Policy and the SecurityManager are deprecated for removal; the project targets Java 21
final class ToolDomainPolicy extends Policy {

    static final Permission TOOL_MARKER = new RuntimePermission("uzzo.sandbox.toolCode");

    /** Installs the policy; to be done before the manager. */
    static void install() {
        Policy.setPolicy(new ToolDomainPolicy());
        containsToolCode(null); // loads and initialises what a check uses
    }

    /** Does the context hold a class of a tool jar? A null context holds none. */
    static boolean containsToolCode(AccessControlContext context) {
        if (context == null) {
            return false;
        }
        try {
            context.checkPermission(TOOL_MARKER);
            return false;
        } catch (AccessControlException e) {
            return true;
        }
    }

    @Override
    public boolean implies(ProtectionDomain domain, Permission permission) {
        return !isTool(domain);
    }

    @Override
    public PermissionCollection getPermissions(ProtectionDomain domain) {
        return permissions(isTool(domain));
    }

    @Override
    public PermissionCollection getPermissions(CodeSource codesource) {
        return permissions(false);
    }

    private static boolean isTool(ProtectionDomain domain) {
        return domain != null && domain.getClassLoader() instanceof ToolClassLoader;
    }

    private static PermissionCollection permissions(boolean tool) {
        Permissions permissions = new Permissions();
        if (!tool) {
            permissions.add(new AllPermission());
        }
        return permissions;
    }
}
