package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool reads and writes only in the directories that its agent's session has been granted,
 * read-only or read-write (sandbox/US-000024). The tools are compiled and loaded as the server
 * does it, so they are tool code; the test itself is server code.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class DirectoryGrantsTest {

    @TempDir
    Path tools;

    @TempDir
    Path work;

    private final MutableClock clock = new MutableClock("2026-12-03T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(clock, sessions);
    private Path project;
    private Path other;

    @BeforeEach
    void install() throws Exception {
        work = work.toRealPath();
        project = Files.createDirectories(work.resolve("viber"));
        other = Files.createDirectories(work.resolve("other"));
        Files.createDirectories(project.resolve("src"));
        Files.writeString(project.resolve("src/Main.java"), "class Main {}");
        Files.writeString(other.resolve("notes.txt"), "secret");
        Files.writeString(other.resolve("lib.jar"), "not really a jar");
        ActiveGrants.use(grants);
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    @Test
    void a_tool_reads_and_lists_inside_a_read_only_directory() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.SESSION);

        then(read("S1", project.resolve("src/Main.java"))).isEqualTo("class Main {}");
        then(list("S1", project.resolve("src"))).isEqualTo("1");
    }

    @Test
    void a_tool_cannot_write_inside_a_read_only_directory() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.SESSION);

        thenThrownBy(() -> write("S1", project.resolve("out.txt"))).hasMessageContaining("denied");
        then(project.resolve("out.txt")).doesNotExist();
    }

    @Test
    void a_tool_creates_changes_and_deletes_inside_a_read_write_directory() throws Exception {
        grants.add("S1", "fs:rw:" + project, Lifetime.SESSION);

        then(writeReadDelete("S1", project.resolve("out.txt"))).isEqualTo("changed");
        then(project.resolve("out.txt")).doesNotExist();
        then(write("S1", project.resolve("new/deep/out.txt"))).isEqualTo("ok");
        then(project.resolve("new/deep/out.txt")).exists();
    }

    @Test
    void a_tool_cannot_reach_outside_the_granted_directory() throws Exception {
        grants.add("S1", "fs:rw:" + project, Lifetime.SESSION);

        thenThrownBy(() -> read("S1", other.resolve("notes.txt"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("S1", other.resolve("out.txt"))).hasMessageContaining("denied");
    }

    @Test
    void path_traversal_is_denied() throws Exception {
        grants.add("S1", "fs:rw:" + project, Lifetime.SESSION);

        thenThrownBy(() -> read("S1", project.resolve("../other/notes.txt"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("S1", project.resolve("nothing-here/../../other/out.txt")))
            .hasMessageContaining("denied");
    }

    @Test
    void a_link_that_leads_outside_is_denied() throws Exception {
        Files.createSymbolicLink(project.resolve("link"), other);
        grants.add("S1", "fs:rw:" + project, Lifetime.SESSION);

        thenThrownBy(() -> read("S1", project.resolve("link/notes.txt"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("S1", project.resolve("link/out.txt"))).hasMessageContaining("denied");
    }

    @Test
    void without_a_grant_nothing_is_read() throws Exception {
        thenThrownBy(() -> read("S1", project.resolve("src/Main.java"))).hasMessageContaining("denied");
        thenThrownBy(() -> read("S1", Path.of("/etc/passwd"))).hasMessageContaining("denied");
    }

    @Test
    void a_session_temporary_directory_is_readable_and_writable_without_a_grant() throws Exception {
        sessions.touch("S1");
        sessions.touch("S2");
        Path temporary = sessions.temporaryDirectory("S1").orElseThrow();

        then(write("S1", temporary.resolve("scratch.txt"))).isEqualTo("ok");
        then(read("S1", temporary.resolve("scratch.txt"))).isEqualTo("x");
        thenThrownBy(() -> read("S2", temporary.resolve("scratch.txt"))).hasMessageContaining("denied");

        sessions.end("S1");

        then(temporary).doesNotExist();
    }

    @Test
    void a_class_or_jar_file_outside_the_class_path_is_not_readable_even_with_a_grant_elsewhere() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.SESSION);

        thenThrownBy(() -> read("S1", other.resolve("lib.jar"))).hasMessageContaining("denied");
    }

    @Test
    void a_grant_of_another_session_does_not_apply() throws Exception {
        grants.add("S1", "fs:rw:" + project, Lifetime.SESSION);
        sessions.touch("S2");

        thenThrownBy(() -> read("S2", project.resolve("src/Main.java"))).hasMessageContaining("denied");
    }

    @Test
    void an_expired_grant_does_not_apply() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.DURATION, Duration.ofMinutes(10));
        then(read("S1", project.resolve("src/Main.java"))).isEqualTo("class Main {}");

        clock.advance(Duration.ofMinutes(11));
        sessions.touch("S1");

        thenThrownBy(() -> read("S1", project.resolve("src/Main.java"))).hasMessageContaining("denied");
    }

    @Test
    void an_ask_grant_allows_nothing_by_itself() throws Exception {
        grants.add("S1", "fs:ro:" + project, Lifetime.ASK);

        thenThrownBy(() -> read("S1", project.resolve("src/Main.java"))).hasMessageContaining("denied");
    }

    @Test
    void a_grant_that_is_not_a_directory_grant_gives_no_file_access() throws Exception {
        grants.add("S1", "http://example.com", Lifetime.SESSION);
        grants.add("S1", "fs:xx:" + project, Lifetime.SESSION);
        grants.add("S1", "fs:ro", Lifetime.SESSION);

        thenThrownBy(() -> read("S1", project.resolve("src/Main.java"))).hasMessageContaining("denied");
    }

    private String read(String session, Path file) throws Exception {
        return run("Read", "return new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\"" + lit(file) + "\")));", session);
    }

    private String list(String session, Path directory) throws Exception {
        return run("List", "try (var s = java.nio.file.Files.list(java.nio.file.Path.of(\"" + lit(directory) + "\"))) { return String.valueOf(s.count()); }", session);
    }

    private String write(String session, Path file) throws Exception {
        return run("Write", "java.nio.file.Path p = java.nio.file.Path.of(\"" + lit(file) + "\");"
            + " java.nio.file.Files.createDirectories(p.getParent()); java.nio.file.Files.writeString(p, \"x\"); return \"ok\";", session);
    }

    private String writeReadDelete(String session, Path file) throws Exception {
        return run("Cycle", "java.nio.file.Path p = java.nio.file.Path.of(\"" + lit(file) + "\");"
            + " java.nio.file.Files.writeString(p, \"created\"); java.nio.file.Files.writeString(p, \"changed\");"
            + " String s = java.nio.file.Files.readString(p); java.nio.file.Files.delete(p); return s;", session);
    }

    /** Every run builds its own jar: a tool is a class of its own and has no state. */
    private String run(String name, String body, String session) throws Exception {
        Path jars = Files.createTempDirectory(tools, name);
        ToolCallback tool = SandboxTools.tool(jars, name, body);
        return tool.call("{}", SandboxTools.session(session));
    }

    private static String lit(Path path) {
        return path.toString().replace("\\", "\\\\");
    }
}
