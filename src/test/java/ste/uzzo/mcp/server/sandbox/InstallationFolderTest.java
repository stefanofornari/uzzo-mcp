package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * No grant opens the server's installation folder, nor lets a tool change the tools directory
 * or move what contains either of them (sandbox/US-000038).
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class InstallationFolderTest {

    @TempDir
    Path work;

    private final MutableClock clock = new MutableClock("2026-12-03T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(clock, sessions);
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private Path parent;
    private Path installation;
    private Path outsideTools;

    @BeforeEach
    void install() throws Exception {
        work = work.toRealPath();
        parent = Files.createDirectories(work.resolve("opt"));
        installation = Files.createDirectories(parent.resolve("uzzo"));
        Files.createDirectories(installation.resolve("config"));
        Files.createDirectories(installation.resolve("lib"));
        Files.createDirectories(installation.resolve("tools"));
        Files.writeString(installation.resolve("config/tool-grants.json"), "{}");
        Files.writeString(installation.resolve("config/uzzo-mcp.conf"), "conf");
        Files.writeString(installation.resolve("lib/server.jar"), "not really a jar");
        Files.writeString(parent.resolve("free.txt"), "free");
        outsideTools = Files.createDirectories(work.resolve("elsewhere/tools"));
        Files.writeString(outsideTools.resolve("a.jar"), "not really a jar");
        ProtectedPaths.use(installation, installation.resolve("tools"));
        ActiveGrants.use(grants);
        ActiveGrants.useApprover((call, resource) -> {
            asked.add(resource);
            return true;
        });
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    @Test
    void a_grant_does_not_open_the_installation_folder() throws Exception {
        grants.add("S1", "fs:rw:" + parent, Lifetime.SESSION);

        thenThrownBy(() -> read("S1", installation.resolve("config/tool-grants.json"))).hasMessageContaining("denied");
        thenThrownBy(() -> list("S1", installation.resolve("config"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("S1", installation.resolve("config/uzzo-mcp.conf"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("S1", installation.resolve("tools/new.jar"))).hasMessageContaining("denied");
        thenThrownBy(() -> delete("S1", installation.resolve("lib/server.jar"))).hasMessageContaining("denied");
        then(installation.resolve("lib/server.jar")).exists();
        thenThrownBy(() -> move("S1", parent, work.resolve("moved"))).hasMessageContaining("denied");
        then(installation).exists();
    }

    @Test
    void the_reason_names_the_path() throws Exception {
        grants.add("S1", "fs:rw:" + parent, Lifetime.SESSION);

        Path file = installation.resolve("config/tool-grants.json");

        then(run("Reason", "try { java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\"" + lit(file) + "\")); return \"read\"; }"
            + " catch (SecurityException e) { return e.getMessage(); }", "S1")).contains(file.toString());
    }

    @Test
    void a_link_into_the_installation_folder_is_denied() throws Exception {
        Files.createSymbolicLink(parent.resolve("link"), installation);
        grants.add("S1", "fs:rw:" + parent, Lifetime.SESSION);

        thenThrownBy(() -> read("S1", parent.resolve("link/config/tool-grants.json"))).hasMessageContaining("denied");
    }

    @Test
    void the_person_is_not_asked() throws Exception {
        grants.add("S1", "fs:rw:" + parent, Lifetime.ASK);

        thenThrownBy(() -> read("S1", installation.resolve("config/tool-grants.json"))).hasMessageContaining("denied");
        then(asked).isEmpty();
    }

    @Test
    void the_rest_of_a_granted_directory_stays_open() throws Exception {
        grants.add("S1", "fs:rw:" + parent, Lifetime.SESSION);

        then(read("S1", parent.resolve("free.txt"))).isEqualTo("free");
        then(write("S1", parent.resolve("out.txt"))).isEqualTo("ok");
        then(parent.resolve("out.txt")).exists();
    }

    @Test
    void a_tools_directory_outside_the_installation_folder_cannot_be_changed() throws Exception {
        ProtectedPaths.use(installation, outsideTools);
        grants.add("S1", "fs:rw:" + work, Lifetime.SESSION);

        thenThrownBy(() -> write("S1", outsideTools.resolve("new.jar"))).hasMessageContaining("denied");
        thenThrownBy(() -> write("S1", outsideTools.resolve("a.jar"))).hasMessageContaining("denied");
        thenThrownBy(() -> delete("S1", outsideTools.resolve("a.jar"))).hasMessageContaining("denied");
        thenThrownBy(() -> move("S1", outsideTools.getParent(), work.resolve("moved"))).hasMessageContaining("denied");
        then(outsideTools.resolve("a.jar")).exists();
        then(outsideTools.resolve("new.jar")).doesNotExist();
        then(write("S1", outsideTools.getParent().resolve("other.txt"))).isEqualTo("ok");
    }

    @Test
    void classes_still_load_from_the_tools_directory() throws Exception {
        ToolCallback tool = SandboxTools.tool(installation.resolve("tools"), "Loaded", "return \"loaded\";");

        then(tool.call("{}", SandboxTools.session("S1"))).isEqualTo("loaded");
    }

    private String read(String session, Path file) throws Exception {
        return run("Read", "return new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\"" + lit(file) + "\")));", session);
    }

    private String list(String session, Path directory) throws Exception {
        return run("List", "try (var s = java.nio.file.Files.list(java.nio.file.Path.of(\"" + lit(directory) + "\"))) { return String.valueOf(s.count()); }", session);
    }

    private String write(String session, Path file) throws Exception {
        return run("Write", "java.nio.file.Files.writeString(java.nio.file.Path.of(\"" + lit(file) + "\"), \"x\"); return \"ok\";", session);
    }

    private String delete(String session, Path file) throws Exception {
        return run("Delete", "java.nio.file.Files.delete(java.nio.file.Path.of(\"" + lit(file) + "\")); return \"ok\";", session);
    }

    private String move(String session, Path from, Path to) throws Exception {
        return run("Move", "java.nio.file.Files.move(java.nio.file.Path.of(\"" + lit(from) + "\"), java.nio.file.Path.of(\"" + lit(to) + "\")); return \"ok\";", session);
    }

    /** Every run builds its own jar, outside the folders under test: a tool is a class of its own. */
    private String run(String name, String body, String session) throws Exception {
        Path jars = Files.createTempDirectory(name);
        ToolCallback tool = SandboxTools.tool(jars, name, body);
        return tool.call("{}", SandboxTools.session(session));
    }

    private static String lit(Path path) {
        return path.toString().replace("\\", "\\\\");
    }
}
