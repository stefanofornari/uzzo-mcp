package ste.uzzo.mcp.server.sandbox;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenCode;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * With tool code on the call stack everything is denied but what the JDK needs to work for the
 * tool (sandbox/US-000021). The tools are compiled at test time into jars of their own and loaded
 * as the server does, so they are tool code; the test itself is server code. Needs
 * {@code -Djava.security.manager=allow}, which Maven Surefire sets.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class DenyByDefaultTest {

    @TempDir
    Path tools;

    @BeforeEach
    void install() {
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
    }

    @Test
    void harmless_tool_formats_computes_and_uses_its_own_threads() throws Exception {
        ToolCallback tool = tool("HarmlessTool", """
            String text = String.format("%s %d %.2f", "a", 1, 2.5)
                + java.time.LocalDate.of(2026, 12, 2).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy"))
                + java.util.regex.Pattern.compile("(\\\\w+)@(\\\\w+)").matcher("a@b").matches()
                + (new java.security.SecureRandom().nextInt() + java.util.UUID.randomUUID().toString()).isEmpty()
                + new java.math.BigDecimal("1.5").multiply(new java.math.BigDecimal("2"));
            String[] fromThread = {null};
            Thread thread = new Thread(() -> fromThread[0] = String.valueOf(java.util.concurrent.CompletableFuture.supplyAsync(() -> 7).join()));
            thread.start();
            thread.join();
            record Point(int x, int y) { }
            return text.length() > 10 ? fromThread[0] + new Point(1, 2) : "short";
            """);

        then(tool.call("{}")).isEqualTo("7Point[x=1, y=2]");
    }

    @Test
    void tool_can_create_a_logger_and_log() throws Exception {
        ToolCallback tool = tool("LoggingTool", """
            java.util.logging.Logger log = java.util.logging.Logger.getLogger("tool.logging." + System.nanoTime());
            log.logp(java.util.logging.Level.INFO, "LoggingTool", "run", () -> "from the tool");
            log.info("again");
            return "logged";
            """);

        then(tool.call("{}")).isEqualTo("logged");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("whatIsNeverGranted")
    void tool_cannot_do_what_is_never_granted(String name, String body, String reason) throws Exception {
        ToolCallback tool = tool(name, body);

        thenThrownBy(() -> tool.call("{}"))
            .hasRootCauseInstanceOf(SecurityException.class)
            .rootCause().hasMessageStartingWith("Denied ").hasMessageContaining(reason);
    }

    static Stream<Arguments> whatIsNeverGranted() {
        return Stream.of(
            Arguments.of("RunProcess", "new ProcessBuilder(\"true\").start().waitFor(); return \"ran\";", "execute"),
            Arguments.of("ExitJvm", "System.exit(3); return \"exited\";", "exitVM"),
            Arguments.of("ReadProperty", "return System.getProperty(\"user.home\");", "user.home"),
            Arguments.of("ReadEnvironment", "return System.getenv(\"PATH\");", "getenv.PATH"),
            Arguments.of("MakeAccessible", """
                java.lang.reflect.Method method = getClass().getDeclaredMethod("run");
                method.setAccessible(true);
                return "accessible";
                """, "suppressAccessChecks"),
            Arguments.of("CreateClassLoader", "return String.valueOf(new java.net.URLClassLoader(new java.net.URL[0]));", "createClassLoader"),
            Arguments.of("LoaderOfServerClass", """
                return String.valueOf(Class.forName("ste.uzzo.mcp.server.sandbox.SandboxInstaller").getClassLoader());
                """, "getClassLoader"),
            Arguments.of("ContextLoader", "return String.valueOf(Thread.currentThread().getContextClassLoader());", "getClassLoader"),
            Arguments.of("SetContextLoader", "Thread.currentThread().setContextClassLoader(null); return \"set\";", "setContextClassLoader"),
            Arguments.of("LoadLibrary", "System.loadLibrary(\"zip\"); return \"loaded\";", "loadLibrary"),
            Arguments.of("ConfigureLogging", "java.util.logging.Logger.getLogger(\"\").setLevel(java.util.logging.Level.OFF); return \"set\";", "LoggingPermission"),
            Arguments.of("ShutdownHook", "Runtime.getRuntime().addShutdownHook(new Thread(() -> { })); return \"added\";", "shutdownHooks"),
            Arguments.of("RedirectOut", "System.setOut(System.out); return \"redirected\";", "setIO"),
            Arguments.of("ShutDownPool", """
                java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(1);
                pool.shutdown();
                return "stopped";
                """, "modifyThread"),
            Arguments.of("ReplaceManager", "System.setSecurityManager(null); return \"replaced\";", "Denied"),
            Arguments.of("UnixSocket", """
                java.nio.channels.SocketChannel channel = java.nio.channels.SocketChannel.open(java.net.StandardProtocolFamily.UNIX);
                channel.connect(java.net.UnixDomainSocketAddress.of("/tmp/uzzo-none.sock"));
                return "connected";
                """, "Denied")
        );
    }

    @Test
    void tool_reads_a_resource_of_its_own_jar() throws Exception {
        ToolCallback tool = tool("OwnResource", """
            try (java.io.InputStream in = getClass().getResourceAsStream("/OwnResource.class")) {
                return String.valueOf(in.readAllBytes().length > 0);
            }
            """);

        then(tool.call("{}")).isEqualTo("true");
    }

    @Test
    void tool_is_denied_through_server_classes_too() throws Exception {
        ToolCallback tool = tool("ThroughServerClass", """
            return String.valueOf(Class.forName("ste.uzzo.mcp.server.sandbox.PropertyReader")
                .getMethod("read", String.class).invoke(null, "user.home"));
            """);

        thenThrownBy(() -> tool.call("{}"))
            .hasRootCauseInstanceOf(SecurityException.class)
            .rootCause().hasMessageContaining("user.home");
    }

    @Test
    void server_code_is_not_affected() {
        thenCode(() -> {
            then(System.getProperty("user.home")).isNotNull();
            then(System.getenv("PATH")).isNotNull();
            Executors.newFixedThreadPool(1).shutdown();
            Thread.currentThread().setContextClassLoader(Thread.currentThread().getContextClassLoader());
        }).doesNotThrowAnyException();
    }

    private ToolCallback tool(String name, String body) throws IOException {
        return SandboxTools.tool(tools, name, body);
    }
}
