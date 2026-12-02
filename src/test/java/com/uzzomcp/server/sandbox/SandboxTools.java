package com.uzzomcp.server.sandbox;

import java.io.IOException;
import java.nio.file.Path;

import com.uzzomcp.server.tools.TestToolJars;
import com.uzzomcp.server.tools.ToolJarLoader;
import org.springframework.ai.tool.ToolCallback;

/** Builds tools for the sandbox tests: tool code that is compiled, packed and loaded as the server does it. */
final class SandboxTools {

    private SandboxTools() {
    }

    /** A tool jar with one parameterless tool named {@code name} whose body is {@code body}, loaded from {@code tools}. */
    static ToolCallback tool(Path tools, String name, String body) throws IOException {
        String source = "import dev.langchain4j.agent.tool.Tool;\n"
            + "public class " + name + " {\n"
            + "    @Tool(name = \"" + name + "\", value = \"test tool\")\n"
            + "    public String run() throws Exception {\n" + body + "\n    }\n"
            + "}\n";
        TestToolJars.create(tools, name + ".jar", name, source);

        return new ToolJarLoader(tools).load().stream()
            .filter(callback -> callback.getToolDefinition().name().equals(name))
            .findFirst()
            .orElseThrow();
    }
}
