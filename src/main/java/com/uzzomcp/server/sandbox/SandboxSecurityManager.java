package com.uzzomcp.server.sandbox;

import java.net.NetPermission;
import java.net.SocketPermission;
import java.net.URLPermission;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.Permission;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

    private static final Logger LOG = LoggerFactory.getLogger(SandboxSecurityManager.class);

    /** Set while a denial is being logged, so logging cannot trigger further checks and logs. */
    private static final ThreadLocal<Boolean> LOGGING = new ThreadLocal<>();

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
        if (isNetwork(permission)) {
            Class<?> tool = toolCodeOnTheStack();
            if (tool != null) {
                logDenial(permission, tool);
                // the client must not learn the details, which go to the server log only
                throw new SecurityException("Execution denied by the server's security policy");
            }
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

    /** The innermost tool class on the call stack, or null when there is none. */
    private Class<?> toolCodeOnTheStack() {
        for (Class<?> type : getClassContext()) {
            if (TOOL_CODE.get(type)) {
                return type;
            }
        }
        return null;
    }

    private static void logDenial(Permission permission, Class<?> tool) {
        if (LOGGING.get() != null) {
            return;
        }
        LOGGING.set(Boolean.TRUE);
        try {
            LOG.warn("Denied {} to tool code from {}", permission, jarOf(tool));
        } finally {
            LOGGING.remove();
        }
    }

    private static String jarOf(Class<?> tool) {
        try {
            Path jar = Paths.get(((ToolClassLoader) tool.getClassLoader()).getURLs()[0].toURI());
            return jar.getFileName().toString();
        } catch (Exception e) {
            return tool.getName();
        }
    }
}
