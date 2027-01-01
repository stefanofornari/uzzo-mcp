package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.tool.ToolCallback;

import ste.uzzo.mcp.server.tools.TestToolJars;
import ste.uzzo.mcp.server.tools.ToolJarLoader;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool reads and writes the environment variables and system properties that the grants file lists
 * for it, and nothing else (sandbox/US-000040).
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class ToolGrantsFileTest {

    private static final String UNSET = "UZZO_TEST_NOT_SET";

    @TempDir
    Path work;

    @BeforeEach
    void install() {
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    private void grants(String json) throws Exception {
        ActiveGrants.useToolGrants(ToolGrants.load(Files.writeString(work.resolve("tool-grants.json"), json)));
    }

    private String call(ToolCallback tool) {
        return tool.call("{}", SandboxTools.session("S1"));
    }

    private ToolCallback tool(String name, String body) throws Exception {
        return SandboxTools.tool(Files.createDirectories(work.resolve("tools-" + name)), name, body);
    }

    @Test
    void a_tool_reads_the_variable_and_the_property_listed_for_it() throws Exception {
        grants("{ \"Read.jar!Read\": { \"varenv\": { \"r\": [\"PATH\"] }, \"sysprops\": { \"r\": [\"user.home\"] } } }");

        then(call(tool("Read", "return System.getenv(\"PATH\") + \"|\" + System.getProperty(\"user.home\");")))
            .isEqualTo(System.getenv("PATH") + "|" + System.getProperty("user.home"));
    }

    @Test
    void a_library_reads_a_listed_variable_in_a_static_initializer() throws Exception {
        grants("{ \"lib.jar!Report\": { \"varenv\": { \"r\": [\"PATH\"] } } }");
        Path jars = Files.createDirectories(work.resolve("lib"));
        TestToolJars.create(jars, "lib.jar", Map.of(
            "Library", "public class Library { static final String PATH = System.getenv(\"PATH\"); }",
            "Report", "import dev.langchain4j.agent.tool.Tool; public class Report { @Tool(name = \"Report\", value = \"t\") "
                + "public String run() { return Library.PATH; } }"));

        ToolCallback report = new ToolJarLoader(jars).load().get(0);

        then(call(report)).isEqualTo(System.getenv("PATH"));
    }

    @Test
    void a_listed_name_that_is_not_set_reads_as_null() throws Exception {
        grants("{ \"Unset.jar!Unset\": { \"varenv\": { \"r\": [\"" + UNSET + "\"] }, \"sysprops\": { \"r\": [\"" + UNSET + "\"] } } }");

        then(call(tool("Unset", "return System.getenv(\"" + UNSET + "\") + \"|\" + System.getProperty(\"" + UNSET + "\");")))
            .isEqualTo("null|null");
    }

    @Test
    void a_tool_sets_and_clears_a_property_listed_as_rw() throws Exception {
        grants("{ \"Write.jar!Write\": { \"sysprops\": { \"rw\": [\"report.locale\"] } } }");

        then(call(tool("Write", "System.setProperty(\"report.locale\", \"it\"); String set = System.getProperty(\"report.locale\");"
            + " System.clearProperty(\"report.locale\"); return set + \"|\" + System.getProperty(\"report.locale\");")))
            .isEqualTo("it|null");
    }

    @Test
    void a_tool_registers_a_shutdown_hook_when_the_file_lists_it_for_the_tool() throws Exception {
        grants("{ \"Hook.jar!Hook\": { \"jvm\": { \"e\": [\"shutdownHooks\"] } } }");

        then(call(tool("Hook", "Thread hook = new Thread(() -> { }); Runtime.getRuntime().addShutdownHook(hook);"
            + " boolean removed = Runtime.getRuntime().removeShutdownHook(hook); return \"added|\" + removed;")))
            .isEqualTo("added|true");
    }

    @Test
    void a_library_registers_a_shutdown_hook_in_a_static_initializer() throws Exception {
        grants("{ \"lib.jar!Report\": { \"jvm\": { \"e\": [\"shutdownHooks\"] } } }");
        Path jars = Files.createDirectories(work.resolve("lib"));
        TestToolJars.create(jars, "lib.jar", Map.of(
            "Library", "public class Library { static final Thread HOOK = new Thread(() -> { });"
                + " static { Runtime.getRuntime().addShutdownHook(HOOK); Runtime.getRuntime().removeShutdownHook(HOOK); } }",
            "Report", "import dev.langchain4j.agent.tool.Tool; public class Report { @Tool(name = \"Report\", value = \"t\") "
                + "public String run() { return String.valueOf(Library.HOOK != null); } }"));

        ToolCallback report = new ToolJarLoader(jars).load().get(0);

        then(call(report)).isEqualTo("true");
    }

    @Test
    void a_tool_sets_the_context_class_loader_when_the_file_lists_it_for_the_tool() throws Exception {
        grants("{ \"Loader.jar!Loader\": { \"jvm\": { \"e\": [\"setContextClassLoader\"] } } }");
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        try {
            then(call(tool("Loader", "Thread.currentThread().setContextClassLoader(null); return \"set\";"))).isEqualTo("set");
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }
    }

    @Test
    void a_tool_overrides_the_context_class_loader_methods_when_the_file_lists_it_for_the_tool() throws Exception {
        String override = "try { System.getSecurityManager().checkPermission("
            + "new RuntimePermission(\"enableContextClassLoaderOverride\")); return \"done\"; }"
            + " catch (SecurityException e) { return e.getMessage(); }";

        grants("{ \"Override.jar!Override\": { \"jvm\": { \"e\": [\"enableContextClassLoaderOverride\"] } } }");
        then(call(tool("Override", override))).isEqualTo("done");

        grants("{ \"Other.jar!Other\": { \"jvm\": { \"e\": [\"enableContextClassLoaderOverride\"] } } }");
        then(call(tool("Override", override))).startsWith("Denied").contains("enableContextClassLoaderOverride");
    }

    @Test
    void a_tool_reads_its_declared_members_and_manages_threads_when_the_file_lists_it_for_the_tool() throws Exception {
        grants("{ \"Reflect.jar!Reflect\": { \"jvm\": { \"e\": [\"accessDeclaredMembers\", \"modifyThread\"] } } }");

        then(call(tool("Reflect", "String.class.getDeclaredMethods(); Thread.currentThread().setName(\"x\");"
            + " java.util.concurrent.Executors.newFixedThreadPool(1).shutdown(); return \"done\";"))).isEqualTo("done");
    }

    @Test
    void declared_members_and_thread_management_are_denied_to_a_tool_the_file_does_not_list_them_for() throws Exception {
        grants("{ \"Other.jar!Other\": { \"jvm\": { \"e\": [\"accessDeclaredMembers\", \"modifyThread\"] } } }");
        String members = "try { String.class.getDeclaredMethods(); return \"read\"; } catch (SecurityException e) { return e.getMessage(); }";
        String threads = "try { java.util.concurrent.Executors.newFixedThreadPool(1).shutdown(); return \"stopped\"; }"
            + " catch (SecurityException e) { return e.getMessage(); }";

        then(call(tool("Members", members))).startsWith("Denied").contains("accessDeclaredMembers");
        then(call(tool("Threads", threads))).startsWith("Denied").contains("modifyThread");
    }

    @Test
    void the_context_class_loader_is_denied_to_a_tool_the_file_does_not_list_it_for() throws Exception {
        grants("{ \"Other.jar!Other\": { \"jvm\": { \"e\": [\"setContextClassLoader\"] } } }");
        String guarded = "try { Thread.currentThread().setContextClassLoader(null); return \"set\"; }"
            + " catch (SecurityException e) { return e.getMessage(); }";

        then(call(tool("Loader", guarded))).startsWith("Denied").contains("setContextClassLoader");
    }

    @Test
    void a_shutdown_hook_is_denied_to_a_tool_the_file_does_not_list_it_for() throws Exception {
        grants("{ \"Other.jar!Other\": { \"jvm\": { \"e\": [\"shutdownHooks\"] }, \"sysprops\": { \"r\": [\"user.home\"] } } }");
        String guarded = "try { Runtime.getRuntime().addShutdownHook(new Thread(() -> { })); return \"added\"; }"
            + " catch (SecurityException e) { return e.getMessage(); }";

        then(call(tool("Hook", guarded))).startsWith("Denied").contains("shutdownHooks");
    }

    @Test
    void a_shutdown_hook_is_denied_when_the_file_lists_other_resources_only() throws Exception {
        grants("{ \"Hook.jar!Hook\": { \"varenv\": { \"r\": [\"PATH\"] } } }");
        String guarded = "try { Runtime.getRuntime().addShutdownHook(new Thread(() -> { })); return \"added\"; }"
            + " catch (SecurityException e) { return e.getMessage(); }";

        then(call(tool("Hook", guarded))).startsWith("Denied").contains("shutdownHooks");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "read the variable PATH | return System.getenv(\"PATH\"); | getenv.PATH",
        "read the property user.name | return System.getProperty(\"user.name\"); | user.name",
        "set the property user.home | System.setProperty(\"user.home\", \"x\"); return \"\"; | user.home",
        "read all environment variables | return String.valueOf(System.getenv()); | getenv.*",
        "get all system properties | return String.valueOf(System.getProperties()); | \"*\"",
        "clear the property user.home | System.clearProperty(\"user.home\"); return \"\"; | user.home"
    })
    void what_the_file_does_not_allow_is_denied_and_the_reason_names_the_permission(String operation, String body, String permission) throws Exception {
        grants("{ \"Denied.jar!Denied\": { \"varenv\": { \"r\": [\"" + UNSET + "\"] }, \"sysprops\": { \"r\": [\"user.home\"] } } }");
        String guarded = "try { " + body + " } catch (SecurityException e) { return e.getMessage(); }";

        then(call(tool("Denied", guarded))).startsWith("Denied").contains(permission);
        then(System.getProperty("user.home")).isNotEqualTo("x");
    }

    @Test
    void a_tool_without_an_entry_is_denied() throws Exception {
        grants("{ \"Other.jar!Other\": { \"sysprops\": { \"r\": [\"user.home\"] } } }");

        thenThrownBy(() -> call(tool("Plain", "return System.getProperty(\"user.home\");"))).hasMessageContaining("denied");
    }

    @Test
    void the_grant_of_one_tool_does_not_reach_another_tool_of_the_jar() throws Exception {
        grants("{ \"two.jar!ToolA\": { \"sysprops\": { \"r\": [\"user.home\"] } } }");
        Path jars = Files.createDirectories(work.resolve("two"));
        String body = " public String run() { return System.getProperty(\"user.home\"); } }";
        TestToolJars.create(jars, "two.jar", Map.of(
            "ToolA", "import dev.langchain4j.agent.tool.Tool; public class ToolA { @Tool(name = \"A\", value = \"t\")" + body,
            "ToolB", "import dev.langchain4j.agent.tool.Tool; public class ToolB { @Tool(name = \"B\", value = \"t\")" + body));
        Map<String, ToolCallback> tools = new java.util.HashMap<>();
        new ToolJarLoader(jars).load().forEach(t -> tools.put(t.getToolDefinition().name(), t));

        then(call(tools.get("A"))).isEqualTo(System.getProperty("user.home"));
        thenThrownBy(() -> call(tools.get("B"))).hasMessageContaining("denied");
    }
}
