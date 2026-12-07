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

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool call that uses an "ask every time" grant makes the server ask the person, once per call
 * (sandbox/US-000034). The questions go to a fake approver; the tools are loaded as the server does.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class AskEveryTimeTest {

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
    void the_person_allows_the_call_and_is_asked_what_and_by_which_tool() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        then(read("S1")).isEqualTo("class Main {}");
        then(asked).containsExactly("Read|fs:ro:" + project);
    }

    @Test
    void the_person_denies_the_call() throws Exception {
        answer.set(false);
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        thenThrownBy(() -> read("S1")).hasMessageContaining("denied");
    }

    @Test
    void a_call_is_asked_once_however_many_times_it_uses_the_grant() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        String result = run("Three", "String a = " + expression() + "; " + expression() + "; return a + " + expression() + ";", "S1");

        then(result).isEqualTo("class Main {}class Main {}");
        then(asked.size()).isEqualTo(1);
    }

    @Test
    void a_denial_lasts_for_the_call() throws Exception {
        answer.set(false);
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        String result = run("Twice", "int denied = 0; for (int i = 0; i < 2; i++) { try { " + expression() + "; } catch (SecurityException e) { denied++; } } return String.valueOf(denied);", "S1");

        then(result).isEqualTo("2");
        then(asked.size()).isEqualTo(1);
    }

    @Test
    void the_next_call_asks_again() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        read("S1");
        read("S1");

        then(asked.size()).isEqualTo(2);
    }

    @Test
    void a_session_grant_is_not_asked() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.SESSION);

        read("S1");

        then(asked).isEmpty();
    }

    @Test
    void what_the_grant_does_not_cover_is_denied_and_not_asked() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        thenThrownBy(() -> run("Etc", "return new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\"/etc/hostname\")));", "S1"))
            .hasMessageContaining("denied");
        then(asked).isEmpty();
    }

    @Test
    void another_session_is_not_asked_and_has_nothing() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);
        sessions.touch("S2");

        thenThrownBy(() -> read("S2")).hasMessageContaining("denied");
        then(asked).isEmpty();
    }

    @Test
    void without_an_approver_an_ask_grant_allows_nothing() throws Exception {
        ActiveGrants.useApprover(null);
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        thenThrownBy(() -> read("S1")).hasMessageContaining("denied");
    }

    @Test
    void an_approver_that_fails_denies() throws Exception {
        ActiveGrants.useApprover((call, resource) -> {
            throw new IllegalStateException("boom");
        });
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        thenThrownBy(() -> read("S1")).hasMessageContaining("denied");
    }

    @Test
    void the_internet_is_asked_too() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.ASK);

        String result = run("Web", "java.net.SocketPermission a = new java.net.SocketPermission(\"example.com:443\", \"connect,resolve\");"
            + " System.getSecurityManager().checkPermission(a);"
            + " System.getSecurityManager().checkPermission(new java.net.SocketPermission(\"other.org:443\", \"connect,resolve\"));"
            + " return \"allowed\";", "S1");

        then(result).isEqualTo("allowed");
        then(asked).containsExactly("Web|https:r:/");
    }

    @Test
    void the_internet_ask_for_https_does_not_cover_http() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.ASK);

        thenThrownBy(() -> run("Plain", "System.getSecurityManager().checkPermission(new java.net.SocketPermission(\"example.com:80\", \"connect,resolve\")); return \"allowed\";", "S1"))
            .hasMessageContaining("denied");
        then(asked).isEmpty();
    }

    private String read(String session) throws Exception {
        return run("Read", "return " + expression() + ";", session);
    }

    /** Java source of the expression that reads the file of the project, as the tool does. */
    private String expression() {
        return "new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\""
            + project.resolve("Main.java").toString().replace("\\", "\\\\") + "\")))";
    }

    private String run(String name, String body, String session) throws Exception {
        Path jars = Files.createTempDirectory(tools, name);
        ToolCallback tool = SandboxTools.tool(jars, name, body);
        return tool.call("{}", SandboxTools.session(session));
    }
}
