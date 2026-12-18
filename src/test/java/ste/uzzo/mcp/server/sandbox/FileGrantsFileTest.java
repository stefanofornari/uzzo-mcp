package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import ste.uzzo.mcp.server.tools.TestToolJars;
import ste.uzzo.mcp.server.tools.ToolJarLoader;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool reads and writes the files and directories that the grants file lists for it, and nothing
 * else (sandbox/US-000043). The tools are compiled and loaded as the server does it, so they are tool
 * code; the test itself is server code.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class FileGrantsFileTest {

    @TempDir
    Path tools;

    @TempDir
    Path work;

    private Path data;
    private Path reports;
    private Path out;
    private Path other;

    @BeforeEach
    void install() throws Exception {
        work = work.toRealPath();
        data = Files.createDirectories(work.resolve("data"));
        reports = Files.createDirectories(data.resolve("reports/2026"));
        out = Files.createDirectories(work.resolve("out"));
        other = Files.createDirectories(work.resolve("other"));
        Files.writeString(data.resolve("report.cfg"), "cfg");
        Files.writeString(data.resolve("other.cfg"), "other");
        Files.writeString(reports.resolve("q4.txt"), "q4");
        Files.writeString(other.resolve("notes.txt"), "secret");
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    private void grants(String tool, String fs) throws Exception {
        grants(tool, fs, work);
    }

    private void grants(String tool, String fs, Path home) throws Exception {
        Path file = Files.writeString(work.resolve("tool-grants.json"),
            "{ \"" + tool + ".jar!" + tool + "\": { \"fs\": " + fs + " } }");
        ActiveGrants.useToolGrants(ToolGrants.load(file, home));
    }

    @Test
    void a_tool_reads_a_listed_file_and_nothing_next_to_it() throws Exception {
        grants("Read", "{ \"r\": [\"" + lit(data.resolve("report.cfg")) + "\"] }");

        then(read("Read", data.resolve("report.cfg"))).isEqualTo("cfg");
        thenThrownBy(() -> read("Read", data.resolve("other.cfg"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("Read", data.resolve("report.cfg"))).hasMessageContaining("denied");
    }

    @Test
    void a_tool_reads_and_lists_inside_a_listed_read_only_directory_but_cannot_write() throws Exception {
        grants("Read", "{ \"r\": [\"" + lit(data) + "/\"] }");

        then(read("Read", reports.resolve("q4.txt"))).isEqualTo("q4");
        then(list("Read", data)).isEqualTo("3");
        thenThrownBy(() -> write("Read", data.resolve("new.txt"))).hasMessageContaining("denied");
        thenThrownBy(() -> delete("Read", reports.resolve("q4.txt"))).hasMessageContaining("denied");
        thenThrownBy(() -> read("Read", other.resolve("notes.txt"))).hasMessageContaining("denied");
    }

    @Test
    void a_name_without_a_trailing_slash_does_not_open_what_is_under_it() throws Exception {
        grants("Read", "{ \"r\": [\"" + lit(data) + "\"] }");

        thenThrownBy(() -> read("Read", data.resolve("report.cfg"))).hasMessageContaining("denied");
    }

    @Test
    void a_tool_creates_changes_renames_and_deletes_inside_a_listed_read_write_directory() throws Exception {
        grants("Cycle", "{ \"rw\": [\"" + lit(out) + "/\"] }");

        then(cycle("Cycle", out)).isEqualTo("changed");
        then(out.resolve("moved.txt")).doesNotExist();
        thenThrownBy(() -> read("Cycle", other.resolve("notes.txt"))).hasMessageContaining("denied");
    }

    @Test
    void path_traversal_and_links_that_lead_outside_are_denied() throws Exception {
        Files.createSymbolicLink(out.resolve("link"), other);
        grants("Read", "{ \"rw\": [\"" + lit(out) + "/\"] }");

        thenThrownBy(() -> read("Read", out.resolve("../other/notes.txt"))).hasMessageContaining("denied");
        thenThrownBy(() -> read("Read", out.resolve("link/notes.txt"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("Read", out.resolve("link/new.txt"))).hasMessageContaining("denied");
    }

    @Test
    void executing_is_never_allowed() throws Exception {
        Path script = Files.writeString(out.resolve("run.sh"), "#!/bin/sh\n");
        grants("Run", "{ \"rw\": [\"" + lit(out) + "/\"] }");

        thenThrownBy(() -> run("Run", "new ProcessBuilder(\"" + lit(script) + "\").start(); return \"started\";"))
            .hasMessageContaining("denied");
    }

    @Test
    void a_leading_tilde_is_the_home_directory_of_the_server_user() throws Exception {
        Path home = Files.createDirectories(work.resolve("home/ste"));
        Files.createDirectories(home.resolve(".config/git"));
        Files.writeString(home.resolve(".config/git/config"), "git");
        Files.createDirectories(work.resolve("home/other"));
        Files.writeString(work.resolve("home/other/config"), "not yours");
        grants("Read", "{ \"r\": [\"~/.config/git/\"] }", home);

        then(read("Read", home.resolve(".config/git/config"))).isEqualTo("git");
        thenThrownBy(() -> read("Read", work.resolve("home/other/config"))).hasMessageContaining("denied");
    }

    @Test
    void a_library_reads_a_listed_file_in_a_static_initializer() throws Exception {
        grants("Report", "{ \"r\": [\"" + lit(data.resolve("report.cfg")) + "\"] }");
        Path jars = Files.createDirectories(work.resolve("lib"));
        TestToolJars.create(jars, "Report.jar", Map.of(
            "Library", "public class Library { static final String CFG; static { try { CFG = new String(java.nio.file.Files.readAllBytes("
                + "java.nio.file.Path.of(\"" + lit(data.resolve("report.cfg")) + "\"))); } catch (java.io.IOException e) { throw new IllegalStateException(e); } } }",
            "Report", "import dev.langchain4j.agent.tool.Tool; public class Report { @Tool(name = \"Report\", value = \"t\") "
                + "public String run() { return Library.CFG; } }"));

        ToolCallback report = new ToolJarLoader(jars).load().get(0);

        then(report.call("{}", SandboxTools.session("S1"))).isEqualTo("cfg");
    }

    @Test
    void the_grant_of_one_tool_does_not_reach_another() throws Exception {
        grants("Read", "{ \"r\": [\"" + lit(data.resolve("report.cfg")) + "\"] }");

        thenThrownBy(() -> read("Peek", data.resolve("report.cfg"))).hasMessageContaining("denied");
    }

    @Test
    void a_file_without_fs_entries_gives_no_file_access() throws Exception {
        Path file = Files.writeString(work.resolve("tool-grants.json"),
            "{ \"Read.jar!Read\": { \"sysprops\": { \"r\": [\"user.home\"] } } }");
        ActiveGrants.useToolGrants(ToolGrants.load(file));

        thenThrownBy(() -> read("Read", data.resolve("report.cfg"))).hasMessageContaining("denied");
    }

    @Test
    void it_adds_to_the_directory_grants_of_the_agent() throws Exception {
        java.time.Clock clock = java.time.Clock.systemUTC();
        SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
        GrantStore store = new GrantStore(clock, sessions);
        ActiveGrants.use(store);
        store.add("S1", "fs:rw:" + out, Lifetime.SESSION);
        grants("Both", "{ \"r\": [\"" + lit(data) + "/\"] }");

        then(run("Both", "return new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\"" + lit(data.resolve("report.cfg")) + "\")))"
            + " + java.nio.file.Files.writeString(java.nio.file.Path.of(\"" + lit(out.resolve("a.txt")) + "\"), \"x\").getFileName();"))
            .isEqualTo("cfga.txt");
    }

    @Test
    void the_installation_folder_stays_closed() throws Exception {
        Path installation = Files.createDirectories(work.resolve("opt/uzzo"));
        Files.createDirectories(installation.resolve("config"));
        Files.writeString(installation.resolve("config/tool-grants.json"), "{}");
        Files.writeString(work.resolve("opt/free.txt"), "free");
        ProtectedPaths.use(installation, Files.createDirectories(installation.resolve("tools")));
        grants("Read", "{ \"rw\": [\"" + lit(work.resolve("opt")) + "/\"] }");

        thenThrownBy(() -> read("Read", installation.resolve("config/tool-grants.json"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("Read", installation.resolve("config/new.txt"))).hasMessageContaining("denied");
        then(read("Read", work.resolve("opt/free.txt"))).isEqualTo("free");
    }

    private String read(String name, Path file) throws Exception {
        return run(name, "return new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\"" + lit(file) + "\")));");
    }

    private String list(String name, Path directory) throws Exception {
        return run(name, "try (var s = java.nio.file.Files.list(java.nio.file.Path.of(\"" + lit(directory) + "\"))) { return String.valueOf(s.count()); }");
    }

    private String write(String name, Path file) throws Exception {
        return run(name, "java.nio.file.Files.writeString(java.nio.file.Path.of(\"" + lit(file) + "\"), \"x\"); return \"ok\";");
    }

    private String delete(String name, Path file) throws Exception {
        return run(name, "java.nio.file.Files.delete(java.nio.file.Path.of(\"" + lit(file) + "\")); return \"ok\";");
    }

    private String cycle(String name, Path directory) throws Exception {
        return run(name, "java.nio.file.Path p = java.nio.file.Path.of(\"" + lit(directory.resolve("result.txt")) + "\");"
            + " java.nio.file.Path m = java.nio.file.Path.of(\"" + lit(directory.resolve("moved.txt")) + "\");"
            + " java.nio.file.Files.writeString(p, \"created\"); java.nio.file.Files.writeString(p, \"changed\");"
            + " java.nio.file.Files.move(p, m); String s = java.nio.file.Files.readString(m); java.nio.file.Files.delete(m); return s;");
    }

    /** Every run builds its own jar, named after the tool: the grants file keys a tool by jar and class. */
    private String run(String name, String body) throws Exception {
        Path jars = Files.createTempDirectory(tools, name);
        ToolCallback tool = SandboxTools.tool(jars, name, body);
        return tool.call("{}", SandboxTools.session("S1"));
    }

    private static String lit(Path path) {
        return path.toString().replace("\\", "\\\\");
    }
}
