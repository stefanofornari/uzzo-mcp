package com.uzzomcp.server.sandbox;

import java.security.Permission;

/**
 * The server's {@link SecurityManager}.
 * <p>
 * For now it restricts nothing: it is the hook the rules are added to by the stories
 * sandbox/US-000005 (server classes stay unrestricted) and sandbox/US-000006 and later
 * (rules for classes loaded from the tools directory).
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
public final class SandboxSecurityManager extends SecurityManager {

    @Override
    public void checkPermission(Permission permission) {
        // allows everything, for now
    }

    @Override
    public void checkPermission(Permission permission, Object context) {
        // allows everything, for now
    }
}
