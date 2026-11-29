package com.uzzomcp.server.sandbox;

import java.net.NetPermission;
import java.net.SocketPermission;
import java.net.URLPermission;
import java.security.Permission;

/**
 * The server's {@link SecurityManager}.
 * <p>
 * It is a pass-through for every class of the server (and Spring, JDK and dependency
 * classes). The rules apply only when tool code is on the call stack, that is a class
 * loaded from a tool jar of the tools directory ({@link ToolClassLoader}), directly or
 * through JDK and library classes it calls. No per-thread marking is used.
 * <p>
 * Rules so far: tool code has no network access (connecting, name resolution, listening,
 * HTTP requests). Other rules come with later stories.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
public final class SandboxSecurityManager extends SecurityManager {

    /** Computed once per class: is it tool code? */
    private static final ClassValue<Boolean> TOOL_CODE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return type.getClassLoader() instanceof ToolClassLoader;
        }
    };

    @Override
    public void checkPermission(Permission permission) {
        // the cheap test comes first: most checks (properties, files, ...) never walk the stack
        if (isNetwork(permission) && toolCodeIsOnTheStack()) {
            // the message is the reason logged by the tool call log (server/US-000020);
            // the client gets a generic message from the tool callback (transport/US-000007)
            throw new SecurityException("Denied " + permission);
        }
    }

    @Override
    public void checkPermission(Permission permission, Object context) {
        checkPermission(permission);
    }

    /**
     * Socket permissions cover connecting, name resolution, listening and accepting; URL
     * permissions are what java.net.http.HttpClient checks in the calling thread, before a
     * connection is made by another one.
     */
    private static boolean isNetwork(Permission permission) {
        return permission instanceof SocketPermission
            || permission instanceof URLPermission
            || (permission instanceof NetPermission && "accessUnixDomainSocket".equals(permission.getName()));
    }

    private boolean toolCodeIsOnTheStack() {
        for (Class<?> type : getClassContext()) {
            if (TOOL_CODE.get(type)) {
                return true;
            }
        }
        return false;
    }
}
