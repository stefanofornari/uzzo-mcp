package com.uzzomcp.server.sandbox;

/**
 * Where the {@link SandboxSecurityManager} finds the grants of the running server.
 * <p>
 * The manager is JVM-wide and is installed before Spring starts, so it cannot be given the
 * {@link GrantStore} as a bean. The server publishes the store here when it is created. Until
 * then (and after {@link #clear()}) nothing is granted: tools stay fully denied.
 */
public final class ActiveGrants {

    private static volatile GrantStore store;

    private ActiveGrants() {
    }

    public static void use(GrantStore grants) {
        store = grants;
    }

    public static void clear() {
        store = null;
    }

    static GrantStore get() {
        return store;
    }
}
