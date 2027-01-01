package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** The grants file lists what each tool may access (sandbox/US-000039). */
class ToolGrantsTest {

    private static final String TOOL = "my-tools.jar!com.example.ReportTool";

    @TempDir
    Path config;

    private Path file(String content) throws Exception {
        return Files.writeString(config.resolve("tool-grants.json"), content);
    }

    @Test
    void a_valid_file_with_comments_gives_the_tool_its_grants() throws Exception {
        ToolGrants grants = ToolGrants.load(file("""
            // who may read what
            {
              /* the report tool */
              "my-tools.jar!com.example.ReportTool": {
                "varenv":   { "r": ["REPORT_HOME"] },
                "sysprops": { "r": ["user.home"], "rw": ["report.locale"] }
              }
            }
            """));

        then(grants.tools()).containsExactly(TOOL);
        then(grants.mayRead(TOOL, "varenv", "REPORT_HOME")).isTrue();
        then(grants.mayWrite(TOOL, "varenv", "REPORT_HOME")).isFalse();
        then(grants.mayRead(TOOL, "sysprops", "user.home")).isTrue();
        then(grants.mayWrite(TOOL, "sysprops", "user.home")).isFalse();
        then(grants.mayRead(TOOL, "sysprops", "report.locale")).isTrue(); // rw includes read
        then(grants.mayWrite(TOOL, "sysprops", "report.locale")).isTrue();
    }

    @Test
    void the_grants_are_for_that_tool_resource_and_name_only() throws Exception {
        ToolGrants grants = ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "sysprops": { "r": ["user.home"] } } }
            """));

        then(grants.mayRead("my-tools.jar!com.example.Other", "sysprops", "user.home")).isFalse();
        then(grants.mayRead(TOOL, "varenv", "user.home")).isFalse();
        then(grants.mayRead(TOOL, "sysprops", "user.dir")).isFalse();
    }

    @Test
    void a_tool_may_execute_the_jvm_operation_listed_for_it() throws Exception {
        ToolGrants grants = ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "jvm": { "e": ["shutdownHooks"] } } }
            """));

        then(grants.mayExecute(TOOL, "jvm", "shutdownHooks")).isTrue();
        then(grants.mayExecute("my-tools.jar!com.example.Other", "jvm", "shutdownHooks")).isFalse();
        then(grants.mayRead(TOOL, "jvm", "shutdownHooks")).isFalse();
        then(grants.mayWrite(TOOL, "jvm", "shutdownHooks")).isFalse();
        then(grants.mayExecute(TOOL, "sysprops", "shutdownHooks")).isFalse();
    }

    @Test
    void the_jvm_operation_processes_is_accepted() throws Exception {
        ToolGrants grants = ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "jvm": { "e": ["processes"] }, "varenv": { "r": ["PATH"] } } }
            """));

        then(grants.mayExecute(TOOL, "jvm", "processes")).isTrue();
        then(grants.mayRead(TOOL, "varenv", "PATH")).isTrue();
    }

    @Test
    void the_jvm_operation_access_user_information_is_still_refused() throws Exception {
        Path file = file("{ \"a.jar!B\": { \"jvm\": { \"e\": [\"accessUserInformation\"] } } }");

        thenThrownBy(() -> ToolGrants.load(file)).isInstanceOf(ToolGrantsException.class)
            .hasMessageContaining(file.toString()).hasMessageContaining("accessUserInformation");
    }

    @Test
    void a_tool_may_access_the_files_and_directories_listed_for_it() throws Exception {
        Path base = config.toRealPath();
        ToolGrants grants = ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "fs": {
                "r":  ["%1$s/report.cfg", "%1$s/reports/"],
                "rw": ["%1$s/out/"]
            } } }
            """.formatted(base)));

        then(grants.mayAccessPath(TOOL, base.resolve("report.cfg"), false)).isTrue();
        then(grants.mayAccessPath(TOOL, base.resolve("report.cfg"), true)).isFalse();
        then(grants.mayAccessPath(TOOL, base.resolve("report.cfg.bak"), false)).isFalse();
        then(grants.mayAccessPath(TOOL, base.resolve("reports"), false)).isTrue();
        then(grants.mayAccessPath(TOOL, base.resolve("reports/2026/q4.txt"), false)).isTrue();
        then(grants.mayAccessPath(TOOL, base.resolve("reports/2026/q4.txt"), true)).isFalse();
        then(grants.mayAccessPath(TOOL, base.resolve("reports-old/q3.txt"), false)).isFalse();
        then(grants.mayAccessPath(TOOL, base.resolve("out/result.txt"), false)).isTrue(); // rw includes read
        then(grants.mayAccessPath(TOOL, base.resolve("out/result.txt"), true)).isTrue();
        then(grants.mayAccessPath(TOOL, base.resolve("other.txt"), false)).isFalse();
    }

    @Test
    void a_name_without_a_trailing_slash_is_a_file_and_does_not_cover_what_is_under_it() throws Exception {
        Path base = config.toRealPath();
        ToolGrants grants = ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "fs": { "r": ["%s/reports"] } } }
            """.formatted(base)));

        then(grants.mayAccessPath(TOOL, base.resolve("reports"), false)).isTrue();
        then(grants.mayAccessPath(TOOL, base.resolve("reports/q4.txt"), false)).isFalse();
    }

    @Test
    void the_fs_grants_are_for_that_tool_only() throws Exception {
        Path base = config.toRealPath();
        ToolGrants grants = ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "fs": { "rw": ["%s/out/"] } } }
            """.formatted(base)));

        then(grants.mayAccessPath("my-tools.jar!com.example.Other", base.resolve("out/result.txt"), false)).isFalse();
        then(grants.mayAccessPath("my-tools.jar!com.example.Other", base.resolve("out/result.txt"), true)).isFalse();
    }

    @Test
    void a_leading_tilde_is_replaced_by_the_home_directory_when_the_file_is_read() throws Exception {
        Path base = config.toRealPath();
        Path home = base.resolve("home/ste");
        ToolGrants grants = ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "fs": {
                "r":  ["~/.gitconfig", "~/.config/git/"],
                "rw": ["~/"]
            } } }
            """), home);

        then(grants.mayAccessPath(TOOL, home.resolve(".gitconfig"), false)).isTrue();
        then(grants.mayAccessPath(TOOL, home.resolve(".config/git/config"), false)).isTrue();
        then(grants.mayAccessPath(TOOL, home.resolve("notes.txt"), true)).isTrue();
        then(grants.mayAccessPath(TOOL, base.resolve("home/other/notes.txt"), false)).isFalse();
    }

    @Test
    void a_path_listed_twice_is_refused_also_when_one_is_written_with_the_tilde() throws Exception {
        Path home = config.toRealPath().resolve("home/ste");
        Path file = file("""
            { "my-tools.jar!com.example.ReportTool": { "fs": { "r": ["~/data/", "%s/data/"] } } }
            """.formatted(home));

        thenThrownBy(() -> ToolGrants.load(file, home))
            .isInstanceOf(ToolGrantsException.class)
            .hasMessageContaining(file.getFileName().toString())
            .hasMessageContaining("more than once");
    }

    @Test
    void a_file_and_a_directory_of_the_same_name_are_two_entries() throws Exception {
        Path base = config.toRealPath();

        ToolGrants.load(file("""
            { "my-tools.jar!com.example.ReportTool": { "fs": { "r": ["%1$s/data", "%1$s/data/"] } } }
            """.formatted(base)));
    }

    @Test
    void a_tilde_cannot_be_replaced_when_there_is_no_home_directory() throws Exception {
        Path file = file("""
            { "my-tools.jar!com.example.ReportTool": { "fs": { "r": ["~/data/"] } } }
            """);

        thenThrownBy(() -> ToolGrants.load(file, null))
            .isInstanceOf(ToolGrantsException.class)
            .hasMessageContaining(file.getFileName().toString())
            .hasMessageContaining("user.home");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "a relative path | { \"a.jar!B\": { \"fs\": { \"r\": [\"data/report.cfg\"] } } }",
        "~user | { \"a.jar!B\": { \"fs\": { \"r\": [\"~ste/data/\"] } } }",
        "a bare ~ | { \"a.jar!B\": { \"fs\": { \"r\": [\"~\"] } } }",
        "a ~ that is not at the start | { \"a.jar!B\": { \"fs\": { \"r\": [\"/data/a~b\"] } } }",
        "a .. segment | { \"a.jar!B\": { \"fs\": { \"r\": [\"/data/../etc/\"] } } }",
        "a .. segment after ~ | { \"a.jar!B\": { \"fs\": { \"r\": [\"~/../other/\"] } } }",
        "the mode e for fs | { \"a.jar!B\": { \"fs\": { \"e\": [\"/data/x\"] } } }",
        "a path listed twice | { \"a.jar!B\": { \"fs\": { \"r\": [\"/data/x\", \"/data/x\"] } } }",
        "a path listed twice, written differently | { \"a.jar!B\": { \"fs\": { \"r\": [\"/data/x\", \"/data//./x\"] } } }",
        "a path listed under both r and rw | { \"a.jar!B\": { \"fs\": { \"r\": [\"/data/x\"], \"rw\": [\"/data/x\"] } } }",
        "a name containing * | { \"a.jar!B\": { \"fs\": { \"r\": [\"/data/*\"] } } }",
        "a blank name | { \"a.jar!B\": { \"fs\": { \"r\": [\" \"] } } }"
    })
    void an_fs_entry_that_cannot_be_trusted_is_refused_naming_the_file(String problem, String content) throws Exception {
        Path file = file(content);

        thenThrownBy(() -> ToolGrants.load(file, config.toRealPath()))
            .isInstanceOf(ToolGrantsException.class)
            .hasMessageContaining(file.toString());
    }

    @Test
    void the_file_shipped_with_the_distribution_is_valid() {
        Path shipped = Path.of("src/main/dist/config/tool-grants.json");

        then(shipped).exists(); // a missing file would load as no grants
        ToolGrants.load(shipped); // throws if the file cannot be trusted
    }

    @Test
    void without_a_file_there_are_no_grants() {
        ToolGrants grants = ToolGrants.load(config.resolve("missing.json"));

        then(grants.tools()).isEmpty();
        then(grants.mayRead(TOOL, "sysprops", "user.home")).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "invalid JSON | { \"a!b\": ",
        "not an object | []",
        "an unknown resource type | { \"a.jar!B\": { \"files\": { \"r\": [\"x\"] } } }",
        "a mode other than r and rw | { \"a.jar!B\": { \"sysprops\": { \"w\": [\"x\"] } } }",
        "the same key twice | { \"a.jar!B\": { \"sysprops\": { \"r\": [\"x\"] } }, \"a.jar!B\": {} }",
        "the same resource twice | { \"a.jar!B\": { \"sysprops\": {}, \"sysprops\": {} } }",
        "a name listed twice | { \"a.jar!B\": { \"sysprops\": { \"r\": [\"x\", \"x\"] } } }",
        "a name in r and rw | { \"a.jar!B\": { \"sysprops\": { \"r\": [\"x\"], \"rw\": [\"x\"] } } }",
        "a name containing * | { \"a.jar!B\": { \"sysprops\": { \"r\": [\"user.*\"] } } }",
        "a tool that is not <jar>!<class> | { \"a.jar\": {} }",
        "the mode r for jvm | { \"a.jar!B\": { \"jvm\": { \"r\": [\"shutdownHooks\"] } } }",
        "the mode e for sysprops | { \"a.jar!B\": { \"sysprops\": { \"e\": [\"user.home\"] } } }",
        "an operation jvm does not know | { \"a.jar!B\": { \"jvm\": { \"e\": [\"exit\"] } } }"
    })
    void a_file_that_cannot_be_trusted_is_refused_naming_the_file_and_the_problem(String problem, String content) throws Exception {
        Path file = file(content);

        thenThrownBy(() -> ToolGrants.load(file))
            .isInstanceOf(ToolGrantsException.class)
            .hasMessageContaining(file.toString())
            .hasMessageContaining(file.getFileName().toString());
    }

    @Test
    void the_message_names_the_problem() throws Exception {
        Path star = file("{ \"a.jar!B\": { \"sysprops\": { \"r\": [\"user.*\"] } } }");
        thenThrownBy(() -> ToolGrants.load(star)).hasMessageContaining("user.*").hasMessageContaining("wildcards");

        Path unknown = file("{ \"a.jar!B\": { \"files\": {} } }");
        thenThrownBy(() -> ToolGrants.load(unknown)).hasMessageContaining("unknown resource type").hasMessageContaining("files");
    }
}
