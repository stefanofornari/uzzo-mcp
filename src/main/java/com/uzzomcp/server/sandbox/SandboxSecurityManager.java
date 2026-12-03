package com.uzzomcp.server.sandbox;

import java.io.FilePermission;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ReflectPermission;
import java.nio.file.Path;
import java.security.Permission;
import java.util.Optional;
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

    /** Where class loading reads class and jar files from; nothing else of that kind is allowed. */
    private final ClassPathRoots classPath;

    public SandboxSecurityManager() {
        this(ClassPathRoots.ofThisJvm());
    }

    SandboxSecurityManager(ClassPathRoots classPath) {
        this.classPath = classPath;
    }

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
     *   <li>reading class and jar files of the JDK, the class path and the tool jars: class loading
     *       goes through them, also when a tool asks for a class or a resource;</li>
     *   <li>the files and directories that a grant of the session covers (sandbox/US-000024);</li>
     *   <li>the class loader and reflection permissions, only when the JDK asks (to link records,
     *       to find resource bundles), never when the tool does it directly.</li>
     * </ul>
     * Everything else is denied. The JDK is warmed up before the manager is installed
     * ({@link JdkWarmup}), so what it initialises on first use is not asked from a tool.
     */
    private boolean alwaysAllowed(Permission permission) {
        if (permission instanceof FilePermission file) {
            return readsClassPathFile(file) || grantedToTheAgent(file);
        }
        if (permission instanceof RuntimePermission && "getClassLoader".equals(permission.getName())) {
            return !askedByTool(CLASS_LOADER_APIS);
        }
        if (permission instanceof ReflectPermission && "suppressAccessChecks".equals(permission.getName())) {
            return !askedByTool(REFLECTION_APIS);
        }
        return false;
    }

    /**
     * Class loading reads class and jar files from the JDK, the class path and the tool jars,
     * also on behalf of a tool. No other class or jar file is readable without a grant.
     */
    private boolean readsClassPathFile(FilePermission permission) {
        String name = permission.getName();
        if (!"read".equals(permission.getActions())
                || !(name.endsWith(".class") || name.endsWith(".jar"))
                || name.contains("..")) { // a path that climbs up is never a class path entry
            return false;
        }
        try {
            Path file = Path.of(name).toAbsolutePath().normalize();
            return ToolClassLoader.isToolJar(file) || classPath.contains(file);
        } catch (RuntimeException e) { // an invalid path
            return false;
        }
    }

    /**
     * Is the file access covered by a directory grant of the session of the call that is running
     * (sandbox/US-000024)? Without a call context, a session or a grant, it is not. Every action
     * must be covered; executing is never allowed.
     */
    private boolean grantedToTheAgent(FilePermission permission) {
        GrantStore grants = ActiveGrants.get();
        CallContext call = CallContext.current().orElse(null);
        if (grants == null || call == null || "<<ALL FILES>>".equals(permission.getName())) {
            return false;
        }
        Optional<Path> target;
        try {
            target = FileGrant.canonical(Path.of(permission.getName()));
        } catch (RuntimeException e) { // an invalid path
            return false;
        }
        if (target.isEmpty()) {
            return false;
        }
        for (String action : permission.getActions().split(",")) {
            FileGrant.Access access = switch (action) {
                case "read", "readlink" -> FileGrant.Access.READ;
                case "write", "delete" -> FileGrant.Access.WRITE;
                default -> null; // execute
            };
            if (access == null || grants.findMatching(call, grant -> FileGrant.parse(grant.resource())
                    .map(g -> g.allows(target.get(), access)).orElse(false)).isEmpty()) {
                return false;
            }
        }
        return true;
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
