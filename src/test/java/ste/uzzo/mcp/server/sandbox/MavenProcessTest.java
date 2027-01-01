package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool starts Maven only when the grants file lists {@code processes} for every tool on the stack and
 * the session of the call holds an active {@code process:e:mvn} grant (sandbox/US-000054). Only
 * {@code mvnw} in the agent's base directory or {@code mvn} in a directory of the {@code PATH} may be
 * started; any other executable stays denied.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class MavenProcessTest {

    @TempDir
    Path work;

    private final MutableClock clock = new MutableClock("2026-12-31T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(clock, sessions);
    private Path bin;
    private Path project;
    private String path;

    @BeforeEach
    void install() throws Exception {
        work = work.toRealPath();
        bin = Files.createDirectories(work.resolve("bin"));
        project = Files.createDirectories(work.resolve("project"));
        script(bin.resolve("mvn"), "path-maven");
        path = bin.toString();
        script(bin.resolve("other"), "other");
        ActiveGrants.use(grants);
        ActiveGrants.useMavenExecutables(new MavenExecutables(() -> path,
            session -> "S1".equals(session) || "S2".equals(session) ? Optional.of(project) : Optional.empty()));
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    @Test
    void with_both_approvals_the_build_runs() throws Exception {
        toolGrants("Mvn", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.SESSION);

        then(call(start("Mvn", bin.resolve("mvn")), "S1")).isEqualTo("path-maven -v|0");
    }

    @Test
    void an_ask_every_time_grant_asks_the_person_once_per_call() throws Exception {
        java.util.List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean allow = new java.util.concurrent.atomic.AtomicBoolean(true);
        ActiveGrants.useApprover((call, resource) -> {
            asked.add(resource);
            return allow.get();
        });
        toolGrants("Mvn", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.ASK);

        then(call(start("Mvn", bin.resolve("mvn")), "S1")).isEqualTo("path-maven -v|0");
        then(asked).containsExactly(ProcessGrant.MAVEN);

        allow.set(false);
        thenThrownBy(() -> call(start("Mvn", bin.resolve("mvn")), "S1"))
            .rootCause().hasMessageStartingWith(SandboxSecurityManager.MAVEN_NOT_ALLOWED);
        then(asked).containsExactly(ProcessGrant.MAVEN, ProcessGrant.MAVEN);
    }

    @Test
    void a_timed_grant_lets_the_build_run() throws Exception {
        toolGrants("Mvn", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.DURATION, Duration.ofMinutes(10));

        then(call(start("Mvn", bin.resolve("mvn")), "S1")).isEqualTo("path-maven -v|0");
    }

    @Test
    void the_project_wrapper_may_be_started() throws Exception {
        script(project.resolve("mvnw"), "wrapper");
        toolGrants("Wrapper", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.SESSION);
        grants.add("S1", "fs:r:" + project, Lifetime.SESSION);

        then(call(start("Wrapper", project.resolve("mvnw")), "S1")).isEqualTo("wrapper -v|0");
    }

    @Test
    void without_the_session_grant_the_start_is_denied_naming_it() throws Exception {
        toolGrants("NoSession", "processes");

        thenThrownBy(() -> call(start("NoSession", bin.resolve("mvn")), "S1"))
            .rootCause().hasMessageStartingWith("Maven builds are not allowed in this session: ").hasMessageContaining("process:e:mvn")
            .hasMessageNotContaining("grants file");
    }

    @Test
    void without_the_grants_file_entry_the_start_is_denied_naming_it() throws Exception {
        toolGrants("Other", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.SESSION);

        thenThrownBy(() -> call(start("NoEntry", bin.resolve("mvn")), "S1"))
            .rootCause().hasMessageStartingWith("Maven builds are not allowed in this session: ").hasMessageContaining("grants file")
            .hasMessageNotContaining("process:e:mvn");
    }

    @Test
    void a_lookup_in_a_path_directory_without_mvn_is_denied_naming_the_approval_not_the_file() throws Exception {
        Path empty = Files.createDirectories(work.resolve("empty-bin"));
        path = empty + java.io.File.pathSeparator + bin;
        toolGrants("Lookup", "processes");

        thenThrownBy(() -> call(start("Lookup", empty.resolve("mvn")), "S1"))
            .rootCause().hasMessage("Maven builds are not allowed in this session: the session has no grant process:e:mvn");
    }

    @Test
    void without_either_approval_the_reason_names_both() throws Exception {
        toolGrants("Other", "processes");

        thenThrownBy(() -> call(start("Neither", bin.resolve("mvn")), "S1"))
            .rootCause().hasMessageContaining("grants file").hasMessageContaining("process:e:mvn");
    }

    @Test
    void another_executable_stays_closed_with_both_approvals() throws Exception {
        toolGrants("Shell", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.SESSION);

        thenThrownBy(() -> call(start("Shell", Path.of("/bin/sh")), "S1")).hasMessageContaining("denied");
        thenThrownBy(() -> call(start("Other", bin.resolve("other")), "S1")).hasMessageContaining("denied");
    }

    @Test
    void a_wrapper_outside_the_base_directory_stays_closed() throws Exception {
        Path elsewhere = Files.createDirectories(work.resolve("elsewhere"));
        script(elsewhere.resolve("mvnw"), "elsewhere");
        toolGrants("Elsewhere", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.SESSION);
        grants.add("S1", "fs:r:" + elsewhere, Lifetime.SESSION);

        thenThrownBy(() -> call(start("Elsewhere", elsewhere.resolve("mvnw")), "S1")).hasMessageContaining("denied");
    }

    @Test
    void the_grant_of_another_session_does_not_apply() throws Exception {
        toolGrants("Session", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.SESSION);
        sessions.touch("S2");

        thenThrownBy(() -> call(start("Session", bin.resolve("mvn")), "S2")).hasMessageContaining("denied");
    }

    @Test
    void processes_alone_does_not_open_other_permissions() throws Exception {
        toolGrants("Exit", "processes");
        grants.add("S1", ProcessGrant.MAVEN, Lifetime.SESSION);

        thenThrownBy(() -> call(SandboxTools.tool(jars("Exit"), "Exit",
            "System.getSecurityManager().checkPermission(new RuntimePermission(\"exitVM.0\")); return \"allowed\";"), "S1"))
            .hasMessageContaining("denied");
    }

    private ToolCallback start(String name, Path executable) throws Exception {
        String exe = executable.toString().replace("\\", "\\\\");
        return SandboxTools.tool(jars(name), name,
            "java.nio.file.Path exe = java.nio.file.Path.of(\"" + exe + "\");"
            + " if (!java.nio.file.Files.isRegularFile(exe) || !java.nio.file.Files.isExecutable(exe)) return \"not found\";"
            + " Process p = new ProcessBuilder(exe.toString(), \"-v\").start();"
            + " String out = new String(p.getInputStream().readAllBytes()).trim();"
            + " return out + \"|\" + p.waitFor();");
    }

    private Path jars(String name) throws Exception {
        return Files.createDirectories(work.resolve("tools-" + name));
    }

    private String call(ToolCallback tool, String session) {
        return tool.call("{}", SandboxTools.session(session));
    }

    private void toolGrants(String tool, String operation) throws Exception {
        ActiveGrants.useToolGrants(ToolGrants.load(Files.writeString(work.resolve("tool-grants.json"),
            "{ \"" + tool + ".jar!" + tool + "\": { \"jvm\": { \"e\": [\"" + operation + "\"] } } }")));
    }

    private static void script(Path file, String name) throws Exception {
        Files.writeString(file, "#!/bin/sh\necho " + name + " \"$@\"\n");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
    }
}
