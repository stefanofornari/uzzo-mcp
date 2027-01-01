package ste.uzzo.mcp.server.tools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import ste.uzzo.mcp.server.approval.Decision;
import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.indexer.ProjectIndexes;
import ste.uzzo.mcp.server.sandbox.ActiveGrants;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.uzzo.mcp.server.sandbox.MavenExecutables;
import ste.uzzo.mcp.server.sandbox.SandboxInstaller;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.uzzo.mcp.server.sandbox.ToolGrants;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * The {@code Maven} tool of uzzo-llm under the sandbox: it runs a build only with the grants-file entry and the
 * session grant {@code process:e:mvn} (sandbox/US-000054). Needs {@code mvn} on the {@code PATH}.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
@ExtendWith(OutputCaptureExtension.class)
class MavenToolsTest {

    private static final Path TOOLS_JAR = Path.of("target/test-tools/uzzo-llm-tools.jar");
    private static final String ID = "7a84b3ea-eddb-11f1-ae82-976b6c1f3868";
    private static final String MAVEN_TOOLS = "uzzo-llm-tools.jar!ste.llm.tools.maven.MavenTools";

    @TempDir
    Path work;

    private Path project;
    private SessionRegistry sessions;
    private AgentRegistration registration;
    private ProjectIndexes indexes;
    private Map<String, ToolCallback> callbacks;

    @BeforeEach
    void setup() throws Exception {
        project = Files.createDirectories(work.resolve("viber")).toRealPath();
        Path tools = Files.createDirectories(work.resolve("tools"));
        Files.copy(TOOLS_JAR, tools.resolve("uzzo-llm-tools.jar"));

        Clock clock = Clock.systemUTC();
        sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
        GrantStore store = new GrantStore(clock, sessions);
        registration = new AgentRegistration(request -> Decisions.all(request, Decision.granted(Lifetime.SESSION)), store, sessions);
        indexes = new ProjectIndexes(() -> null, Duration.ofMillis(100));
        callbacks = new ToolJarLoader(tools, sessions, registration, name -> java.util.Optional.empty(), indexes).load().stream()
            .collect(Collectors.toMap(callback -> callback.getToolDefinition().name(), callback -> callback));

        new SandboxInstaller().install();
        ActiveGrants.use(store);
        ActiveGrants.useMavenExecutables(MavenExecutables.of(
            session -> registration.agent(session).map(AgentRegistration.Agent::baseDirectory)));
    }

    @AfterEach
    void teardown() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
        indexes.close();
    }

    @Test
    void with_both_approvals_the_build_runs() throws Exception {
        grantsFile("\"jvm\": { \"e\": [\"processes\"] }, \"varenv\": { \"r\": [\"PATH\"] }");
        register("S1", "fs:r:" + project, "process:e:mvn");

        String result = call("S1", "{\"arguments\": [\"-v\"]}");

        then(result).contains("exitCode=0").contains("Apache Maven");
    }

    @Test
    void the_project_wrapper_is_preferred() throws Exception {
        Path wrapper = project.resolve("mvnw");
        Files.writeString(wrapper, "#!/bin/sh\necho project-wrapper \"$@\"\n");
        Files.setPosixFilePermissions(wrapper, PosixFilePermissions.fromString("rwxr-xr-x"));
        grantsFile("\"jvm\": { \"e\": [\"processes\"] }, \"varenv\": { \"r\": [\"PATH\"] }");
        register("S1", "fs:r:" + project, "process:e:mvn");

        then(call("S1", "{\"arguments\": [\"-v\"]}")).contains("project-wrapper -v").contains("exitCode=0");
    }

    @Test
    void without_the_session_grant_the_call_fails_with_a_tool_error() throws Exception {
        grantsFile("\"jvm\": { \"e\": [\"processes\"] }, \"varenv\": { \"r\": [\"PATH\"] }");
        register("S1", "fs:r:" + project);

        thenThrownBy(() -> call("S1", "{\"arguments\": [\"-v\"]}")).hasMessageContaining("denied");
    }

    @Test
    void without_the_grants_file_entry_the_call_fails_with_a_tool_error() throws Exception {
        grantsFile("\"varenv\": { \"r\": [\"PATH\"] }");
        register("S1", "fs:r:" + project, "process:e:mvn");

        thenThrownBy(() -> call("S1", "{\"arguments\": [\"-v\"]}")).hasMessageContaining("denied");
    }

    @Test
    void a_build_leaves_a_warning_before_the_outcome(CapturedOutput output) throws Exception {
        wrapper();
        grantsFile("\"jvm\": { \"e\": [\"processes\"] }, \"varenv\": { \"r\": [\"PATH\"] }");
        register("S1", "fs:r:" + project, "process:e:mvn");

        call("S1", "{\"arguments\": [\"clean\", \"test\"]}");

        String warning = output.getAll().lines().filter(line -> line.contains("Maven build started")).findFirst().orElseThrow();
        then(warning).contains("WARN").contains("UzzoCoder").contains(ID).contains("S1").contains(project.toString())
            .contains("clean test").contains("outside the sandbox");
        then(output.getAll().indexOf("Maven build started")).isLessThan(output.getAll().indexOf("Tool call finished: Maven"));
        then(output.getAll().lines().filter(line -> line.contains("Maven build started"))).hasSize(1);
    }

    @Test
    void a_denied_call_does_not_warn_of_a_build(CapturedOutput output) throws Exception {
        wrapper();
        grantsFile("\"jvm\": { \"e\": [\"processes\"] }, \"varenv\": { \"r\": [\"PATH\"] }");
        register("S1", "fs:r:" + project);

        thenThrownBy(() -> call("S1", "{\"arguments\": [\"clean\"]}")).hasMessageContaining("denied");

        then(output.getAll()).doesNotContain("Maven build started")
            .contains("status=DENIED").contains("the session has no grant process:e:mvn");
    }

    private void wrapper() throws Exception {
        Path wrapper = project.resolve("mvnw");
        Files.writeString(wrapper, "#!/bin/sh\necho project-wrapper \"$@\"\n");
        Files.setPosixFilePermissions(wrapper, PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    private void grantsFile(String entry) throws Exception {
        ActiveGrants.useToolGrants(ToolGrants.load(Files.writeString(work.resolve("tool-grants.json"),
            "{ \"" + MAVEN_TOOLS + "\": { " + entry + " } }")));
    }

    private void register(String session, String... grants) throws Exception {
        sessions.touch(session);
        registration.register(session, "UzzoCoder", ID, project.toString(), List.of(grants));
    }

    private String call(String session, String arguments) {
        McpSyncServerExchange exchange = org.mockito.Mockito.mock(McpSyncServerExchange.class);
        org.mockito.Mockito.when(exchange.sessionId()).thenReturn(session);
        ToolContext context = new ToolContext(Map.of(McpToolUtils.TOOL_CONTEXT_MCP_EXCHANGE_KEY, exchange));
        return callbacks.get("Maven").call(arguments, context);
    }
}
