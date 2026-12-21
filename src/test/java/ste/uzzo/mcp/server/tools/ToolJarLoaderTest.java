package ste.uzzo.mcp.server.tools;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Verifies how tools are loaded from the tools directory (tools/US-000002).
 */
@ExtendWith(OutputCaptureExtension.class)
class ToolJarLoaderTest {

    @TempDir
    Path tools;

    @Test
    void tool_in_a_jar_is_registered_with_its_name_and_description() throws IOException {
        TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);

        List<ToolCallback> loaded = new ToolJarLoader(tools).load();

        then(loaded).hasSize(1);
        then(loaded.get(0).getToolDefinition().name()).isEqualTo("Echo");
        then(loaded.get(0).getToolDefinition().description()).isEqualTo("Says hello");
        then(loaded.get(0).call("{}")).isEqualTo("hello from the jar");
    }

    @Test
    void the_tool_classes_found_are_named_by_jar_and_class() throws IOException {
        TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);
        ToolJarLoader loader = new ToolJarLoader(tools);

        loader.load();

        then(loader.toolClasses()).containsExactly("echo.jar!EchoTool");
    }

    @Test
    void tool_class_comes_from_the_tool_jar_not_from_the_server_classpath() throws Exception {
        Path jar = TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);

        List<ToolCallback> loaded = new ToolJarLoader(tools).load();

        Class<?> type = ((JarToolCallback) loaded.get(0)).toolClass();
        then(Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath())
            .isEqualTo(jar.toRealPath());
    }

    @Test
    void a_tool_class_also_on_the_server_classpath_is_not_registered(CapturedOutput output) throws IOException {
        // it would be loaded by the server's class loader and so run unsandboxed
        String entry = "ste/uzzo/mcp/demo/GetPublicAddress.class";
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(tools.resolve("shadowed.jar")));
                InputStream in = getClass().getClassLoader().getResourceAsStream(entry)) {
            jar.putNextEntry(new JarEntry(entry));
            in.transferTo(jar);
        }
        ToolJarLoader loader = new ToolJarLoader(tools);

        List<ToolCallback> loaded = loader.load();

        then(loaded).isEmpty();
        then(loader.toolClasses()).isEmpty();
        then(output.getAll()).contains("would not be sandboxed");
    }

    @Test
    void missing_tools_directory_gives_no_tools_and_is_logged(CapturedOutput output) {
        List<ToolCallback> loaded = new ToolJarLoader(tools.resolve("does-not-exist")).load();

        then(loaded).isEmpty();
        then(output.getAll()).contains("not found");
    }

    @Test
    void jar_without_tools_is_ignored_and_other_jars_are_still_loaded() throws IOException {
        TestToolJars.create(tools, "a-plain.jar", "PlainClass", "public class PlainClass { public String hi() { return \"hi\"; } }");
        TestToolJars.create(tools, "b-echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);

        List<ToolCallback> loaded = new ToolJarLoader(tools).load();

        then(loaded).hasSize(1);
        then(loaded.get(0).getToolDefinition().name()).isEqualTo("Echo");
    }

    @Test
    void invalid_jar_is_skipped_with_a_warning_and_other_jars_are_still_loaded(CapturedOutput output) throws IOException {
        Files.writeString(tools.resolve("a-broken.jar"), "this is not a jar");
        TestToolJars.create(tools, "b-echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);

        List<ToolCallback> loaded = new ToolJarLoader(tools).load();

        then(loaded).hasSize(1);
        then(output.getAll()).contains("Skipping a-broken.jar");
    }

    @Test
    void parameter_tool_is_registered_with_a_schema_and_receives_call_arguments() throws IOException {
        TestToolJars.create(tools, "params.jar", "ParamTool", """
            import dev.langchain4j.agent.tool.Tool;
            import dev.langchain4j.agent.tool.P;
            public class ParamTool {
                @Tool(name = "WithParam", value = "Needs an argument")
                public String run(@P(description = "text to uppercase") String text) { return text.toUpperCase(); }
            }
            """);

        List<ToolCallback> loaded = new ToolJarLoader(tools).load();

        then(loaded).hasSize(1);
        then(loaded.get(0).getToolDefinition().inputSchema())
            .contains("\"text\"")
            .contains("\"type\":\"string\"")
            .contains("text to uppercase")
            .contains("\"required\":[\"text\"]");
        then(loaded.get(0).call("{\"text\":\"hello\"}")).isEqualTo("HELLO");
    }

    @Test
    void simple_numeric_and_boolean_arguments_are_converted() throws IOException {
        TestToolJars.create(tools, "simple-types.jar", "SimpleTypesTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class SimpleTypesTool {
                @Tool(name = "SimpleTypes")
                public String run(int count, boolean enabled, double ratio) {
                    return count + ":" + enabled + ":" + ratio;
                }
            }
            """);
        ToolCallback tool = new ToolJarLoader(tools).load().get(0);

        then(tool.call("{\"count\":3,\"enabled\":true,\"ratio\":1.5}")).isEqualTo("3:true:1.5");
    }

    @Test
    void list_parameter_is_exposed_as_an_array_schema_and_receives_the_elements() throws IOException {
        TestToolJars.create(tools, "list.jar", "ListTool", """
            import java.util.List;
            import dev.langchain4j.agent.tool.Tool;
            import dev.langchain4j.agent.tool.P;
            public class ListTool {
                @Tool(name = "Join")
                public String run(@P(description = "the names") List<String> names, List<Integer> numbers) {
                    return String.join(",", names) + ":" + numbers;
                }
            }
            """);
        ToolCallback tool = new ToolJarLoader(tools).load().get(0);

        then(tool.getToolDefinition().inputSchema())
            .contains("\"names\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"description\":\"the names\"}")
            .contains("\"numbers\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        then(tool.call("{\"names\":[\"a\",\"b\"],\"numbers\":[1,2]}")).isEqualTo("a,b:[1, 2]");
        then(tool.call("{\"names\":[],\"numbers\":[]}")).isEqualTo(":[]");
    }

    @Test
    void list_argument_that_is_not_a_list_of_the_element_type_is_rejected() throws IOException {
        TestToolJars.create(tools, "list-invalid.jar", "ListInvalidTool", """
            import java.util.List;
            import dev.langchain4j.agent.tool.Tool;
            public class ListInvalidTool {
                @Tool(name = "ListInvalid")
                public String run(List<String> paths) { return "invoked"; }
            }
            """);
        ToolCallback tool = new ToolJarLoader(tools).load().get(0);

        thenThrownBy(() -> tool.call("{\"paths\":\"a\"}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool ListInvalid: invalid arguments: argument 'paths' must be an array");
        thenThrownBy(() -> tool.call("{\"paths\":[\"a\",1]}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool ListInvalid: invalid arguments: argument 'paths[1]' must be string");
    }

    @Test
    void list_of_unsupported_elements_is_not_registered() throws IOException {
        TestToolJars.create(tools, "list-unsupported.jar", "ListUnsupportedTool", """
            import java.util.List;
            import dev.langchain4j.agent.tool.Tool;
            public class ListUnsupportedTool {
                @Tool(name = "Raw")
                public String raw(List paths) { return ""; }
                @Tool(name = "Nested")
                public String nested(List<List<String>> paths) { return ""; }
            }
            """);

        then(new ToolJarLoader(tools).load()).isEmpty();
    }

    @Test
    void optional_primitive_arguments_are_omitted_from_required_and_use_the_primitive_default() throws IOException {
        TestToolJars.create(tools, "optional.jar", "OptionalTool", """
            import dev.langchain4j.agent.tool.Tool;
            import dev.langchain4j.agent.tool.P;
            public class OptionalTool {
                @Tool(name = "Optional")
                public String run(@P(required = false) int count) { return String.valueOf(count); }
            }
            """);
        ToolCallback tool = new ToolJarLoader(tools).load().get(0);

        then(tool.getToolDefinition().inputSchema()).contains("\"required\":[]");
        then(tool.call("{}")).isEqualTo("0");
    }

    @Test
    void missing_required_argument_fails_with_a_safe_message_naming_the_parameter() throws IOException {
        TestToolJars.create(tools, "required.jar", "RequiredTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class RequiredTool {
                @Tool(name = "Required")
                public String run(String text) { return text; }
            }
            """);
        ToolCallback tool = new ToolJarLoader(tools).load().get(0);

        thenThrownBy(() -> tool.call("{}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool Required: invalid arguments: missing required argument 'text'")
            .hasMessageNotContaining("at com.");
    }

    @Test
    void an_argument_of_the_wrong_type_is_rejected_before_the_method_is_invoked() throws IOException {
        TestToolJars.create(tools, "integer.jar", "IntegerTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class IntegerTool {
                @Tool(name = "Integer")
                public String run(int count) { return "invoked"; }
            }
            """);
        ToolCallback tool = new ToolJarLoader(tools).load().get(0);

        thenThrownBy(() -> tool.call("{\"count\":\"abc\"}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool Integer: invalid arguments: argument 'count' must be an integer")
            .hasMessageNotContaining("invoked");
    }

    @Test
    void tool_failure_is_reported_with_a_generic_message_and_keeps_the_cause() throws IOException {
        TestToolJars.create(tools, "fail.jar", "FailTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class FailTool {
                @Tool(name = "Fail", value = "Always fails")
                public String run() { throw new IllegalStateException("boom"); }
            }
            """);

        ToolCallback tool = new ToolJarLoader(tools).load().get(0);

        org.assertj.core.api.BDDAssertions.thenThrownBy(() -> tool.call("{}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Tool Fail: execution failed: boom")
            .hasRootCauseMessage("boom");
    }
}
