package ste.uzzo.mcp.server.sandbox;

import java.io.FilePermission;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ReflectPermission;
import java.security.AccessControlContext;
import java.net.NetPermission;
import java.net.SocketPermission;
import java.net.URI;
import java.net.URLPermission;
import java.nio.file.Path;
import java.security.Permission;
import java.security.SecurityPermission;
import java.util.Optional;
import java.util.PropertyPermission;
import java.util.function.Predicate;
import java.util.Set;
import java.util.logging.LoggingPermission;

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
        preload();
    }

    /**
     * Loads and initialises, before the manager is installed, every class that a check uses. Loading
     * one later, while a check is running, makes the check load the class that is being defined
     * ({@code LinkageError}), as it does for {@link ToolClassLoader}.
     */
    private static void preload() {
        CallContext.current();
        ActiveGrants.get();
        ProtectedPaths.preload();
        ToolGrants.preload();
        FileGrant.parse(null);
        InternetGrant.parse(null);
        UserInfoGrant.parse(null);
        InternetGrant.forPort(0);
        InternetGrant.forScheme("");
        FileGrant.canonical(Path.of("."));
        new GrantStore(java.time.Clock.systemUTC(), new SessionRegistry(java.time.Clock.systemUTC(), SessionRegistry.DEFAULT_IDLE_TIMEOUT))
            .findMatching(null, grant -> false);
        ToolAccessApprover.class.getName();
        new java.util.concurrent.CompletableFuture<Boolean>().complete(Boolean.TRUE);
        Lifetime.values();
        Grant.class.getName();
        STACK.walk(frames -> frames.count());
    }

    /** The manager's own work (finding out what a class is) must not be checked again. */
    private final ThreadLocal<Boolean> checking = new ThreadLocal<>();

    @Override
    public void checkPermission(Permission permission) {
        check(permission, null);
    }

    /**
     * The JDK passes the context captured at the start of a request for the checks of an
     * {@code HttpClient}, made on threads of its own: the context is judged as well as the stack.
     */
    @Override
    public void checkPermission(Permission permission, Object context) {
        check(permission, context instanceof AccessControlContext access ? access : null);
    }

    private void check(Permission permission, AccessControlContext context) {
        if (checking.get() != null) {
            return;
        }
        checking.set(Boolean.TRUE);
        try {
            if (isRestricted(permission, context) && !alwaysAllowed(permission)) {
                // the message is the reason logged by the tool call log (server/US-000020);
                // the client gets a generic message from the tool callback (transport/US-000007)
                String maven = mavenReason(permission);
                throw new SecurityException(maven.isEmpty() ? "Denied " + permission : maven);
            }
        } finally {
            checking.remove();
        }
    }

    /**
     * What a tool is always allowed, because the JDK needs it to work for the tool, whoever asks:
     * <ul>
     *   <li>reading class and jar files of the JDK, the class path and the tool jars: class loading
     *       goes through them, also when a tool asks for a class or a resource;</li>
     *   <li>reading and writing inside the temporary directory of the session;</li>
     *   <li>the files and directories that a grant of the session covers (sandbox/US-000024);</li>
     *   <li>the connections, name lookups and requests that an internet grant of the session covers
     *       (sandbox/US-000025);</li>
     *   <li>looking up the user and group that own a file, when a user information grant of the session
     *       covers it (sandbox/US-000044);</li>
     *   <li>reading, and writing system properties, and reading environment variables, that the grants file
     *       lists for every tool on the stack (sandbox/US-000040);</li>
     *   <li>the files and directories that the grants file lists for every tool on the stack, read-only or
     *       read-write (sandbox/US-000043);</li>
     *   <li>registering and removing shutdown hooks, when the grants file lists {@code shutdownHooks} for the
     *       resource {@code jvm} of every tool on the stack (sandbox/US-000042), and setting the context class
     *       loader of a thread, when it lists {@code setContextClassLoader}, reflecting on the declared members of a
     *       class ({@code accessDeclaredMembers}) and managing threads ({@code modifyThread}) and overriding the context class loader methods of a
     *       {@code Thread} subclass ({@code enableContextClassLoaderOverride}), when it lists them
     *       (indexer/US-000048, sandbox/US-000057);</li>
     *   <li>the class loader and reflection permissions, only when the JDK asks (to link records,
     *       to find resource bundles), never when the tool does it directly.</li>
     * </ul>
     * Everything else is denied. The JDK is warmed up before the manager is installed
     * ({@link JdkWarmup}), so what it initialises on first use is not asked from a tool.
     */
    private boolean alwaysAllowed(Permission permission) {
        if (grantedByTheGrantsFile(permission)) {
            return true;
        }
        if (permission instanceof FilePermission file) {
            if (startsMaven(file) && missingForMaven().isEmpty()) {
                if (file.getActions().contains("execute") && processBuilderIsStarting()) {
                    MavenBuildLog.started(CallContext.current().orElseThrow(), file.getName()); // server/US-000056
                }
                return true;
            }
            return readsClassPathFile(file) || grantedToTheAgent(file) || grantedFileByTheGrantsFile(file)
                || readsResolverServiceFile(file);
        }
        if (permission instanceof SocketPermission socket) {
            return connectsToTheInternet(socket);
        }
        if (permission instanceof URLPermission url) {
            return requestsOverTheInternet(url);
        }
        if (isInternetSupport(permission)) {
            return hasInternetGrant(null);
        }
        if (permission instanceof LoggingPermission) {
            return jdkIsSettingUpLogging();
        }
        if (permission instanceof RuntimePermission && "getClassLoader".equals(permission.getName())) {
            return !askedByTool(CLASS_LOADER_APIS);
        }
        if (permission instanceof RuntimePermission && ACCESS_USER_INFORMATION.equals(permission.getName())) {
            return grantedUserInformation();
        }
        if (permission instanceof ReflectPermission && "suppressAccessChecks".equals(permission.getName())) {
            return !askedByTool(REFLECTION_APIS);
        }
        if (permission instanceof RuntimePermission && PROCESS_PIPES.contains(permission.getName())) {
            return jdkIsStartingAProcess() && missingForMaven().isEmpty();
        }
        return false;
    }

    private static final String ENVIRONMENT_PREFIX = "getenv.";

    /** The start of the reason of a denied Maven check (sandbox/US-000054). */
    static final String MAVEN_NOT_ALLOWED = "Maven builds are not allowed in this session: ";

    /**
     * What the JDK asks for while it starts a process (sandbox/US-000054): connecting the pipes of the child and,
     * for the first process of the JVM, creating its process reaper thread.
     */
    private static final Set<String> PROCESS_PIPES = Set.of(
        "readFileDescriptor", "writeFileDescriptor", "enableContextClassLoaderOverride");

    /** Is {@code ProcessBuilder.start} checking the executable, right before the process is started? */
    private boolean processBuilderIsStarting() {
        return STACK.walk(frames -> frames.anyMatch(frame ->
            "java.lang.ProcessBuilder".equals(frame.getClassName()) && "start".equals(frame.getMethodName())));
    }

    /** Is the JDK starting a process ({@code ProcessImpl}), so that the permission is not asked by the tool directly? */
    private boolean jdkIsStartingAProcess() {
        return STACK.walk(frames -> frames.anyMatch(frame -> "java.lang.ProcessImpl".equals(frame.getClassName())));
    }

    /**
     * Is it the check, read or start of the Maven of the running call's session (sandbox/US-000054)? Only
     * reading and executing, of {@code mvnw} in the agent's base directory or {@code mvn} on the {@code PATH}.
     */
    private boolean startsMaven(FilePermission permission) {
        MavenExecutables executables = ActiveGrants.mavenExecutables();
        CallContext call = CallContext.current().orElse(null);
        String name = permission.getName();
        if (executables == null || call == null || "<<ALL FILES>>".equals(name)) {
            return false;
        }
        for (String action : permission.getActions().split(",")) {
            if (!"read".equals(action) && !"execute".equals(action)) {
                return false;
            }
        }
        try {
            Path file = Path.of(name);
            return executables.isMaven(call.sessionId(), file);
        } catch (RuntimeException e) { // an invalid path
            return false;
        }
    }

    /**
     * What is missing to start Maven: the {@code processes} entry of the grants file for every tool on the
     * stack, the {@code process:e:mvn} grant of the session, or both; empty if nothing is.
     */
    private String missingForMaven() {
        ToolGrants tools = ActiveGrants.toolGrants();
        boolean listed = tools != null
            && everyToolOnTheStackIsGranted(tool -> tools.mayExecute(tool, ToolGrants.JVM, ToolGrants.PROCESSES));
        GrantStore grants = ActiveGrants.get();
        CallContext call = CallContext.current().orElse(null);
        // like every other grant of the agent: active, asked at use, or renewed when expired; the person is
        // asked only when the grants file allows the tool to start Maven
        boolean granted = grants != null && call != null && (listed
            ? covered(grants, call, grant -> ProcessGrant.isMaven(grant.resource()))
            : grants.findMatching(call, grant -> ProcessGrant.isMaven(grant.resource())).isPresent());
        if (listed && granted) {
            return "";
        }
        if (!listed && !granted) {
            return "the grants file does not list jvm e processes for the tool, and the session has no grant "
                + ProcessGrant.MAVEN;
        }
        return listed ? "the session has no grant " + ProcessGrant.MAVEN
            : "the grants file does not list jvm e processes for the tool";
    }

    /**
     * The reason of the denial of a check on a Maven executable, which the tool call log shows (server/US-000020):
     * what approval is missing, not the file, because the check may only be the tool looking for {@code mvn} in
     * a directory of the {@code PATH} where there is none. Empty when the check is not about Maven.
     */
    private String mavenReason(Permission permission) {
        if (!(permission instanceof FilePermission file)) {
            return "";
        }
        try {
            MavenExecutables executables = ActiveGrants.mavenExecutables();
            CallContext call = CallContext.current().orElse(null);
            if (executables == null || call == null || !executables.isMaven(call.sessionId(), Path.of(file.getName()))) {
                return "";
            }
        } catch (RuntimeException e) {
            return "";
        }
        String missing = missingForMaven();
        return missing.isEmpty() ? "" : MAVEN_NOT_ALLOWED + missing;
    }


    /** The permission the JDK checks to look up the user and group that own a file (sandbox/US-000044). */
    private static final String ACCESS_USER_INFORMATION = "accessUserInformation";

    /**
     * Is it the read of one environment variable, the read or write of one system property, or the
     * registration of a shutdown hook that the grants file lists for the tool (sandbox/US-000040,
     * sandbox/US-000042)? The tool is the one of the class loader of tool code on
     * the stack, so it needs no session or call context and also works in static initializers and threads
     * of the tool; if several tools are on the stack, each must be granted. {@code getenv()} and
     * {@code getProperties()} ask for a name with a wildcard, which no entry can list, so they stay denied.
     */
    private boolean grantedByTheGrantsFile(Permission permission) {
        ToolGrants grants = ActiveGrants.toolGrants();
        if (grants == null) {
            return false;
        }
        String resource;
        String name;
        boolean write = false;
        boolean execute = false;
        if (permission instanceof PropertyPermission) {
            resource = "sysprops";
            name = permission.getName();
            write = permission.getActions().contains("write");
        } else if (permission instanceof RuntimePermission && permission.getName().startsWith(ENVIRONMENT_PREFIX)) {
            resource = "varenv";
            name = permission.getName().substring(ENVIRONMENT_PREFIX.length());
        } else if (permission instanceof RuntimePermission
                && ToolGrants.JVM_OPERATIONS.contains(permission.getName())) {
            resource = ToolGrants.JVM;
            name = permission.getName();
            execute = true;
        } else {
            return false;
        }
        boolean mayWrite = write;
        boolean mayExecute = execute;
        return everyToolOnTheStackIsGranted(tool -> mayExecute ? grants.mayExecute(tool, resource, name)
                : mayWrite ? grants.mayWrite(tool, resource, name) : grants.mayRead(tool, resource, name));
    }

    /**
     * Is there tool code on the stack, and does the grants file allow what is asked for every tool there?
     * The tool is the one of the class loader of the tool code, so no session or call context is needed.
     */
    private boolean everyToolOnTheStackIsGranted(Predicate<String> granted) {
        boolean toolFound = false;
        for (Class<?> type : getClassContext()) {
            if (TOOL_CODE.get(type)) {
                String tool = ((ToolClassLoader) type.getClassLoader()).tool();
                if (tool == null || !granted.test(tool)) {
                    return false;
                }
                toolFound = true;
            }
        }
        return toolFound;
    }

    /**
     * Is the file access one that the grants file lists for every tool on the stack, as a file or as
     * a directory that contains it (sandbox/US-000043)? The path is compared in its canonical form, as
     * for the directory grants of an agent, so {@code ..} and links that lead outside do not match;
     * the installation folder stays closed whatever the file says, and executing is never allowed.
     */
    private boolean grantedFileByTheGrantsFile(FilePermission permission) {
        ToolGrants grants = ActiveGrants.toolGrants();
        if (grants == null || !grants.listsPaths() || "<<ALL FILES>>".equals(permission.getName())) {
            return false;
        }
        boolean write = false;
        for (String action : permission.getActions().split(",")) {
            switch (action) {
                case "read", "readlink" -> { }
                case "write", "delete" -> write = true;
                default -> {
                    return false; // execute
                }
            }
        }
        Path target;
        try {
            target = FileGrant.canonical(Path.of(permission.getName())).orElse(null);
        } catch (RuntimeException e) { // an invalid path
            return false;
        }
        if (target == null || ProtectedPaths.denies(target, write ? FileGrant.Access.WRITE : FileGrant.Access.READ)) {
            return false;
        }
        Path granted = target;
        boolean writes = write;
        return everyToolOnTheStackIsGranted(tool -> grants.mayAccessPath(tool, granted, writes));
    }

    /** The steps of {@code java.util.logging} that ask for the control permission to set itself up. */
    private static final Set<String> LOGGING_SETUP_STEPS = Set.of(
        "doSetParent", "initStatic", "initializeGlobalHandlers", "loadLoggerHandlers"
    );

    /**
     * A tool that creates a logger or logs for the first time makes the JDK set the logger and the default
     * handlers up, which it does in a {@code doPrivileged} block that this manager ignores. That is
     * allowed, because it is the JDK that changes the configuration; a tool that does it directly
     * ({@code setLevel}, {@code addHandler}, {@code reset}...) has none of those steps on the stack and is denied.
     */
    private boolean jdkIsSettingUpLogging() {
        return STACK.walk(frames -> frames.anyMatch(frame ->
            "java.util.logging.LogManager".equals(frame.getClassName())
                && LOGGING_SETUP_STEPS.contains(frame.getMethodName())));
    }

    private static final StackWalker STACK = StackWalker.getInstance();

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
            if (access == null || ProtectedPaths.denies(target.get(), access)
                    || !(grants.isSessionTemporaryPath(call, target.get())
                    || covered(grants, call, grant -> FileGrant.parse(grant.resource())
                        .map(g -> g.allows(target.get(), access)).orElse(false)))) {
                return false;
            }
        }
        return true;
    }

    /** What the JDK reads about the network while it works for a tool that has an internet grant. */
    private static final Set<String> NETWORK_PROPERTIES = Set.of(
        "java.version", "java.net.useSystemProxies",
        "http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort", "http.nonProxyHosts",
        "socksProxyHost", "socksProxyPort", "socksProxyVersion", "proxyHost", "proxyPort", "jdk.http.maxHeaderSize",
        "sun.net.inetaddr.ttl", "sun.net.inetaddr.negative.ttl"
    );

    private static final Set<String> NETWORK_PROPERTY_PREFIXES = Set.of("jdk.httpclient.", "jdk.tls.", "jsse.");

    private static final Set<String> NETWORK_SECURITY_PROPERTIES = Set.of(
        "getProperty.networkaddress.cache.ttl", "getProperty.networkaddress.cache.negative.ttl"
    );

    /**
     * The other permissions that the JDK asks for to resolve a name or to run a request of
     * {@code java.net.http.HttpClient}, measured on a real request (sandbox/US-000025). They give
     * a tool nothing by themselves and are allowed only while the session has an internet grant.
     * {@code accessDeclaredMembers} only when the JDK asks, never when the tool does it directly.
     */
    private boolean isInternetSupport(Permission permission) {
        String name = permission.getName();
        if (permission instanceof NetPermission) {
            return "getProxySelector".equals(name);
        }
        if (permission instanceof PropertyPermission) {
            return "read".equals(permission.getActions())
                && (NETWORK_PROPERTIES.contains(name) || NETWORK_PROPERTY_PREFIXES.stream().anyMatch(name::startsWith));
        }
        if (permission instanceof SecurityPermission) {
            return NETWORK_SECURITY_PROPERTIES.contains(name);
        }
        if (permission instanceof RuntimePermission) {
            return "accessClassInPackage.sun.net.util".equals(name)
                || "accessSystemModules".equals(name)
                || ("accessDeclaredMembers".equals(name) && !askedByTool(CLASS_LOADER_APIS));
        }
        return false;
    }

    /** Name resolution looks for a resolver provider among the files of the class path. */
    private boolean readsResolverServiceFile(FilePermission permission) {
        String name = permission.getName();
        if (!"read".equals(permission.getActions())
                || !name.endsWith("META-INF/services/java.net.spi.InetAddressResolverProvider")
                || name.contains("..")) {
            return false;
        }
        try {
            return classPath.contains(Path.of(name).toAbsolutePath().normalize()) && hasInternetGrant(null);
        } catch (RuntimeException e) { // an invalid path
            return false;
        }
    }

    /**
     * Connecting to port 80 needs an http grant and to port 443 an https grant, to any host;
     * resolving a name, with no port, needs any internet grant. Listening and accepting are
     * never allowed, nor is any other port.
     */
    private boolean connectsToTheInternet(SocketPermission permission) {
        Set<String> actions = Set.of(permission.getActions().split(","));
        if (!Set.of("connect", "resolve").containsAll(actions)) {
            return false; // accept, listen
        }
        String name = permission.getName();
        int colon = name.lastIndexOf(':');
        boolean hasPort = colon >= 0 && !(name.startsWith("[") && colon < name.indexOf(']'));
        if (!hasPort) {
            return actions.equals(Set.of("resolve")) && hasInternetGrant(null);
        }
        try {
            return InternetGrant.forPort(Integer.parseInt(name.substring(colon + 1)))
                .map(this::hasInternetGrant).orElse(false);
        } catch (NumberFormatException e) { // a range of ports, or none
            return false;
        }
    }

    /** The request of an HttpClient: only the URL permission is asked in the tool's thread. */
    private boolean requestsOverTheInternet(URLPermission permission) {
        try {
            URI url = URI.create(permission.getName());
            Optional<InternetGrant> grant = InternetGrant.forScheme(url.getScheme());
            int port = url.getPort() == -1 ? grant.map(InternetGrant::port).orElse(-1) : url.getPort();
            return grant.filter(g -> g.port() == port).map(this::hasInternetGrant).orElse(false);
        } catch (RuntimeException e) { // a name that is not a URL
            return false;
        }
    }

    /**
     * Is the user or group of a file being looked up by tool code of a call whose session holds an
     * active {@code userinfo:r:/} grant (sandbox/US-000044)? Without a call context, a session or a
     * grant, it is not; the file itself still needs its own grant.
     */
    private boolean grantedUserInformation() {
        GrantStore grants = ActiveGrants.get();
        CallContext call = CallContext.current().orElse(null);
        return grants != null && call != null && covered(grants, call,
            grant -> UserInfoGrant.parse(grant.resource()).isPresent());
    }

    /** Has the session of the running call an active internet grant (of the kind, or of any kind if null)? */
    private boolean hasInternetGrant(InternetGrant kind) {
        GrantStore grants = ActiveGrants.get();
        CallContext call = CallContext.current().orElse(null);
        return grants != null && call != null && covered(grants, call,
            grant -> InternetGrant.parse(grant.resource()).filter(g -> kind == null || g == kind).isPresent());
    }

    /**
     * Does a grant of the call's session cover the operation? An ASK grant covers it only if the
     * person allows it, asked once per call and grant (sandbox/US-000034).
     */
    private boolean covered(GrantStore grants, CallContext call, java.util.function.Predicate<Grant> matches) {
        if (grants.findMatching(call, matches).isPresent()) {
            return true;
        }
        Optional<Grant> ask = grants.findAsking(call, matches);
        if (ask.isPresent()) {
            return askThePerson(call, ask.get().resource());
        }
        Optional<Grant> expired = grants.findExpired(call, matches);
        return expired.isPresent() && askToRenew(grants, call, expired.get().resource());
    }

    /**
     * The first thread of a call that needs the grant asks, the others of the same call wait for that
     * answer; a denial lasts for the call too. Without an approver, or for a call that has ended, the
     * answer is no.
     */
    private static final org.slf4j.Logger ASK_LOG = org.slf4j.LoggerFactory.getLogger(SandboxSecurityManager.class);

    private boolean askThePerson(CallContext call, String resource) {
        ToolAccessApprover approver = ActiveGrants.approver();
        if (approver == null || !call.isActive()) {
            return false;
        }
        return askOnce(call, resource, resource, () -> approver.allow(call, resource));
    }

    /**
     * The person is asked to renew a timed grant that has expired, once per call and grant like any
     * other question; what is chosen replaces the expired grant (sandbox/US-000046).
     */
    private boolean askToRenew(GrantStore grants, CallContext call, String resource) {
        ToolAccessApprover approver = ActiveGrants.approver();
        if (approver == null || !call.isActive()) {
            return false;
        }
        return askOnce(call, "expired|" + resource, resource, () -> {
            Optional<ToolAccessApprover.Renewal> renewal = approver.renew(call, resource);
            renewal.ifPresent(chosen -> {
                if (chosen.lifetime() == Lifetime.ASK) {
                    call.answers().put(resource, java.util.concurrent.CompletableFuture.completedFuture(true));
                }
                grants.renew(call.sessionId(), resource, chosen.lifetime(), chosen.duration());
            });
            return renewal.isPresent();
        });
    }

    private boolean askOnce(CallContext call, String key, String resource, java.util.function.BooleanSupplier question) {
        java.util.concurrent.CompletableFuture<Boolean> mine = new java.util.concurrent.CompletableFuture<>();
        java.util.concurrent.CompletableFuture<Boolean> known = call.answers().putIfAbsent(key, mine);
        if (known == null) {
            boolean allowed = false;
            long start = System.nanoTime();
            ASK_LOG.info("Tool '{}' waits for the person to answer the access request '{}'", call.toolName(), resource);
            try {
                allowed = question.getAsBoolean();
            } catch (RuntimeException e) {
                ASK_LOG.warn("Access request '{}' of tool '{}' failed, denied: {}", resource, call.toolName(), e.toString());
                allowed = false;
            } finally {
                mine.complete(allowed);
            }
            ASK_LOG.info("Access request '{}' of tool '{}' {} after {}ms", resource, call.toolName(),
                allowed ? "allowed" : "denied", (System.nanoTime() - start) / 1_000_000);
            return allowed;
        }
        try {
            return known.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.ExecutionException e) {
            return false;
        }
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

    /**
     * Restricted: tool code on the stack, or in the context the JDK passes with the check. An
     * {@code HttpClient} checks every request and every redirect in a thread of its own, against the
     * context captured when the tool made the request (sandbox/US-000025). That thread has no call
     * context, so it finds no grant: redirects are denied, until each session has its own class
     * loader (tools/US-000029) and the session can be told from the tool's domain.
     */
    private boolean isRestricted(Permission permission, AccessControlContext context) {
        return toolCodeIsOnTheStack() || ToolDomainPolicy.containsToolCode(context);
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
