package com.uzzomcp.server.sandbox;

import java.io.FilePermission;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ReflectPermission;
import java.security.Permission;
import java.util.Set;

/**
 * The server's {@link SecurityManager}.
 * <p>
 * It is a pass-through for every class of the server (and Spring, JDK and dependency
 * classes). The rules apply only when tool code is on the call stack, that is a class
 * loaded from a tool jar of the tools directory ({@link ToolClassLoader}), directly or
 * through JDK and library classes it calls. {@code doPrivileged} does not lift them, and no
 * per-thread marking is used.
 * <p>
 * With tool code on the stack everything is denied, except the few permissions in
 * {@link #alwaysAllowed(Permission)}, which the JDK itself needs to do harmless work on a
 * tool's behalf. The reason of a denial is the denied permission, which is what the tool call
 * log shows (server/US-000020).
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
public final class SandboxSecurityManager extends SecurityManager {

    /**
     * Loaded now, before the manager is installed: loading it later, while a check is running,
     * would make the check load the class that is being defined.
     */
    private static final Class<?> TOOL_CLASS_LOADER = ToolClassLoader.class;

    /** Computed once per class: is it tool code? */
    private static final ClassValue<Boolean> TOOL_CODE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return TOOL_CLASS_LOADER.isInstance(type.getClassLoader());
        }
    };

    /** The APIs that ask for the class loader permission on behalf of their caller. */
    private static final Set<Class<?>> CLASS_LOADER_APIS = Set.of(Class.class, ClassLoader.class, Thread.class);

    /** The APIs that ask for the reflection permission on behalf of their caller. */
    private static final Set<Class<?>> REFLECTION_APIS = Set.of(
        AccessibleObject.class, Field.class, Method.class, Constructor.class,
        MethodHandles.class, MethodHandles.Lookup.class
    );

    /** The manager's own work (finding out what a class is) must not be checked again. */
    private final ThreadLocal<Boolean> checking = new ThreadLocal<>();

    @Override
    public void checkPermission(Permission permission) {
        if (checking.get() != null) {
            return;
        }
        checking.set(Boolean.TRUE);
        try {
            if (toolCodeIsOnTheStack() && !alwaysAllowed(permission)) {
                // the message is the reason logged by the tool call log (server/US-000020);
                // the client gets a generic message from the tool callback (transport/US-000007)
                throw new SecurityException("Denied " + permission);
            }
        } finally {
            checking.remove();
        }
    }

    @Override
    public void checkPermission(Permission permission, Object context) {
        checkPermission(permission);
    }

    /**
     * What a tool is always allowed, because the JDK needs it to work for the tool, whoever asks:
     * <ul>
     *   <li>reading class and jar files: class loading goes through the class path, also when a
     *       tool asks for a class or a resource;</li>
     *   <li>the class loader and reflection permissions, only when the JDK asks (to link records,
     *       to find resource bundles), never when the tool does it directly.</li>
     * </ul>
     * Everything else is denied. The JDK is warmed up before the manager is installed
     * ({@link JdkWarmup}), so what it initialises on first use is not asked from a tool.
     */
    private boolean alwaysAllowed(Permission permission) {
        if (permission instanceof FilePermission) {
            return readsClassOrJarFile(permission);
        }
        if (permission instanceof RuntimePermission && "getClassLoader".equals(permission.getName())) {
            return !askedByTool(CLASS_LOADER_APIS);
        }
        if (permission instanceof ReflectPermission && "suppressAccessChecks".equals(permission.getName())) {
            return !askedByTool(REFLECTION_APIS);
        }
        return false;
    }

    private static boolean readsClassOrJarFile(Permission permission) {
        String path = permission.getName();
        return "read".equals(permission.getActions())
            && (path.endsWith(".class") || path.endsWith(".jar"))
            && !path.contains(".."); // a path that climbs up is never a class path entry
    }

    /**
     * Is the code that called the API that asks for the permission tool code? The frames of the
     * manager and of the API itself are skipped; the next one is the caller.
     */
    private boolean askedByTool(Set<Class<?>> apis) {
        Class<?>[] stack = getClassContext();
        for (Class<?> type : stack) {
            if (type != SandboxSecurityManager.class && !apis.contains(type)) {
                return TOOL_CODE.get(type);
            }
        }
        return false;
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
