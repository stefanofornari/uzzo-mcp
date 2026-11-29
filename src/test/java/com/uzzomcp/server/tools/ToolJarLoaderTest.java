package com.uzzomcp.server.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.BDDAssertions.then;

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
    void tool_class_comes_from_the_tool_jar_not_from_the_server_classpath() throws Exception {
        Path jar = TestToolJars.create(tools, "echo.jar", "EchoTool", TestToolJars.ECHO_SOURCE);

        List<ToolCallback> loaded = new ToolJarLoader(tools).load();

        Class<?> type = ((JarToolCallback) loaded.get(0)).toolClass();
        then(Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath())
            .isEqualTo(jar.toRealPath());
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
    void tool_with_parameters_is_skipped_with_a_warning(CapturedOutput output) throws IOException {
        TestToolJars.create(tools, "params.jar", "ParamTool", """
            import dev.langchain4j.agent.tool.Tool;
            public class ParamTool {
                @Tool(name = "WithParam", value = "Needs an argument")
                public String run(String input) { return input; }
            }
            """);

        List<ToolCallback> loaded = new ToolJarLoader(tools).load();

        then(loaded).isEmpty();
        then(output.getAll()).contains("Skipping tool WithParam");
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
            .hasMessage("Tool Fail: execution failed")
            .hasRootCauseMessage("boom");
    }
}
