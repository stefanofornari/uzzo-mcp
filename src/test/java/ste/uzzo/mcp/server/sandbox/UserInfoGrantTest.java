package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import ste.uzzo.mcp.server.tools.TestToolJars;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool looks up the user and group that own files only when the session of the running call
 * holds an active {@code userinfo:r:/} grant (sandbox/US-000044). The permission is the one the
 * JDK checks when the owner of a file is read; the file itself still needs a filesystem grant.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class UserInfoGrantTest {

    @TempDir
    Path tools;

    @TempDir
    Path work;

    private final MutableClock clock = new MutableClock("2026-12-05T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(clock, sessions);
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final AtomicBoolean answer = new AtomicBoolean(true);
    private Path project;

    @BeforeEach
    void install() throws Exception {
        work = work.toRealPath();
        project = Files.createDirectories(work.resolve("viber"));
        Files.writeString(project.resolve("Main.java"), "class Main {}");
        ActiveGrants.use(grants);
        ActiveGrants.useApprover((call, resource) -> {
            asked.add(call.toolName() + "|" + resource);
            return answer.get();
        });
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    @Test
    void a_session_grant_allows_looking_up_the_owner_of_a_file() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.SESSION);
        grants.add("S1", "fs:r:" + project, Lifetime.SESSION);
        String owner = Files.getOwner(project.resolve("Main.java")).getName();

        then(run("Owner", "return java.nio.file.Files.getOwner(java.nio.file.Path.of(\"" + lit(project.resolve("Main.java"))
            + "\")).getName();", "S1")).isEqualTo(owner);
        then(asked).isEmpty();
    }

    @Test
    void a_session_grant_allows_the_jdk_permission_directly() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.SESSION);

        then(check("S1", "new RuntimePermission(\"accessUserInformation\")")).isEqualTo("allowed");
    }

    @Test
    void the_grant_does_not_give_access_to_the_file_itself() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.SESSION);

        thenThrownBy(() -> run("Read", "return new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\""
            + lit(project.resolve("Main.java")) + "\")));", "S1")).hasMessageContaining("denied");
        thenThrownBy(() -> run("Owner", "return java.nio.file.Files.getOwner(java.nio.file.Path.of(\""
            + lit(project.resolve("Main.java")) + "\")).getName();", "S1")).hasMessageContaining("denied");
    }

    @Test
    void a_file_grant_does_not_allow_looking_up_the_owner() throws Exception {
        grants.add("S1", "fs:r:" + project, Lifetime.SESSION);

        thenThrownBy(() -> run("Owner", "return java.nio.file.Files.getOwner(java.nio.file.Path.of(\""
            + lit(project.resolve("Main.java")) + "\")).getName();", "S1"))
            .hasRootCauseInstanceOf(SecurityException.class)
            .rootCause().hasMessageContaining("accessUserInformation");
    }

    @Test
    void without_a_grant_the_permission_is_denied_naming_it() throws Exception {
        thenThrownBy(() -> check("S0", "new RuntimePermission(\"accessUserInformation\")"))
            .hasRootCauseInstanceOf(SecurityException.class)
            .rootCause().hasMessageStartingWith("Denied ")
                .hasMessageContaining("java.lang.RuntimePermission").hasMessageContaining("accessUserInformation");
    }

    @Test
    void a_grant_of_another_session_does_not_apply() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.SESSION);
        sessions.touch("S2");

        thenThrownBy(() -> check("S2", "new RuntimePermission(\"accessUserInformation\")"))
            .hasMessageContaining("denied");
    }

    @Test
    void a_session_grant_ends_with_its_session() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.SESSION);

        sessions.end("S1");

        thenThrownBy(() -> check("S1", "new RuntimePermission(\"accessUserInformation\")"))
            .hasMessageContaining("denied");
    }

    @Test
    void an_expired_grant_does_not_apply() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.DURATION, Duration.ofMinutes(10));
        then(check("S1", "new RuntimePermission(\"accessUserInformation\")")).isEqualTo("allowed");

        clock.advance(Duration.ofMinutes(11));
        sessions.touch("S1");

        thenThrownBy(() -> check("S1", "new RuntimePermission(\"accessUserInformation\")"))
            .hasMessageContaining("denied");
    }

    @Test
    void a_malformed_userinfo_grant_gives_no_access() throws Exception {
        for (String grant : List.of("userinfo:rw:/", "userinfo:ro:/", "userinfo:r:/home", "userinfo:r", "userinfo")) {
            grants.add("S1", grant, Lifetime.SESSION);
        }

        thenThrownBy(() -> check("S1", "new RuntimePermission(\"accessUserInformation\")"))
            .hasMessageContaining("denied");
    }

    @Test
    void an_ask_grant_asks_once_for_the_call_and_allows_it() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.ASK);

        String result = run("Check", "java.lang.SecurityManager manager = System.getSecurityManager();"
            + " java.lang.RuntimePermission permission = new java.lang.RuntimePermission(\"accessUserInformation\");"
            + " manager.checkPermission(permission); manager.checkPermission(permission); return \"allowed\";", "S1");

        then(result).isEqualTo("allowed");
        then(asked).containsExactly("Check|userinfo:r:/");
    }

    @Test
    void an_ask_grant_asks_again_for_the_next_call() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.ASK);

        check("S1", "new RuntimePermission(\"accessUserInformation\")");
        check("S1", "new RuntimePermission(\"accessUserInformation\")");

        then(asked).hasSize(2);
    }

    @Test
    void a_denied_ask_grant_denies_the_operation() throws Exception {
        answer.set(false);
        grants.add("S1", "userinfo:r:/", Lifetime.ASK);

        thenThrownBy(() -> check("S1", "new RuntimePermission(\"accessUserInformation\")"))
            .hasRootCauseInstanceOf(SecurityException.class)
            .rootCause().hasMessageContaining("accessUserInformation");
        then(asked).containsExactly("Check|userinfo:r:/");
    }

    @Test
    void no_call_context_gives_nothing() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.SESSION);
        Path jar = TestToolJars.create(tools, "static-check.jar", "StaticCheck", """
            public class StaticCheck {
                static {
                    System.getSecurityManager().checkPermission(new java.lang.RuntimePermission("accessUserInformation"));
                }
            }
            """);

        try (ToolClassLoader loader = new ToolClassLoader(jar.toUri().toURL(), getClass().getClassLoader())) {
            thenThrownBy(() -> Class.forName("StaticCheck", true, loader))
                .hasRootCauseInstanceOf(SecurityException.class)
                .rootCause().hasMessageContaining("accessUserInformation");
        }
    }

    @Test
    void a_userinfo_grant_does_not_open_other_permissions() throws Exception {
        grants.add("S1", "userinfo:r:/", Lifetime.SESSION);

        thenThrownBy(() -> check("S1", "new RuntimePermission(\"exitVM.0\")"))
            .hasMessageContaining("denied");
        thenThrownBy(() -> check("S1", "new RuntimePermission(\"createClassLoader\")"))
            .hasMessageContaining("denied");
        thenThrownBy(() -> check("S1", "new java.io.FilePermission(\"/etc/passwd\", \"read\")"))
            .hasMessageContaining("denied");
    }

    private String check(String session, String permission) throws Exception {
        return run("Check", "System.getSecurityManager().checkPermission(" + permission + "); return \"allowed\";", session);
    }

    private String run(String name, String body, String session) throws Exception {
        Path jars = Files.createTempDirectory(tools, name);
        ToolCallback tool = SandboxTools.tool(jars, name, body);
        return tool.call("{}", SandboxTools.session(session));
    }

    private static String lit(Path path) {
        return path.toString().replace("\\", "\\\\");
    }
}
