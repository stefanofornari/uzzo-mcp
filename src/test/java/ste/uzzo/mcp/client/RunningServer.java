package ste.uzzo.mcp.client;

import java.io.IOException;
import java.nio.file.Path;

import ste.uzzo.mcp.server.advertisement.LoopbackAdvertisementTestConfiguration;
import ste.uzzo.mcp.server.UzzoMcpApplication;
import ste.uzzo.mcp.server.approval.AgentApprover;
import ste.uzzo.mcp.server.tools.TestToolJars;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

/** A real server, on a random port, with the tool jars it is given; stopped by {@link #close()}. */
final class RunningServer implements AutoCloseable {

    private final ConfigurableApplicationContext context;
    private final int port;

    private RunningServer(ConfigurableApplicationContext context) {
        this.context = context;
        this.port = Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
    }

    /** Starts a server whose tools directory holds a tool {@code toolName} returning {@code text}, for each given tool. */
    static RunningServer start(Path toolsDir, String... toolNames) throws IOException {
        return start(toolsDir, null, toolNames);
    }

    /** As above, and the given approver answers the requests of the agents instead of the dialog. */
    static RunningServer start(Path toolsDir, AgentApprover approver, String... toolNames) throws IOException {
        for (String toolName : toolNames) {
            String className = toolName + "Tool";
            TestToolJars.create(toolsDir, toolName + ".jar", className, source(className, toolName));
        }
        SpringApplicationBuilder builder = new SpringApplicationBuilder(UzzoMcpApplication.class, LoopbackAdvertisementTestConfiguration.class);
        if (approver != null) {
            builder.initializers(context -> ((GenericApplicationContext) context)
                .registerBean("agentApprover", AgentApprover.class, () -> approver));
        }
        return new RunningServer(builder
            .run("--server.port=0", "--uzzo.tools.dir=" + toolsDir));
    }

    /** Creates a tool provider for this server. */
    ServerToolProvider createProvider() {
        return ServerToolProvider.of(url());
    }

    int port() {
        return port;
    }

    String url() {
        return "http://localhost:" + port + "/mcp";
    }

    <T> T bean(Class<T> type) {
        return context.getBean(type);
    }

    boolean running() {
        return context.isActive();
    }

    @Override
    public void close() {
        context.close();
    }

    /**
     * Tool {@code Echo} returns "hello from the jar"; {@code Boom} always fails;
     * {@code Connect} tries to open a socket (denied by sandbox); any other
     * name returns "I am NAME".
     */
    private static String source(String className, String toolName) {
        String body = switch (toolName) {
            case "Echo" -> "return \"hello from the jar\";";
            case "Boom" -> "throw new IllegalStateException(\"secret internal detail\");";
            case "Connect" -> """
                try (java.net.Socket s = new java.net.Socket("localhost", 80)) {
                    return "connected";
                }""";
            default -> "return \"I am " + toolName + "\";";
        };
        String throwsClause = toolName.equals("Connect") ? "throws Exception " : "";
        return "import dev.langchain4j.agent.tool.Tool;\n"
            + "public class " + className + " {\n"
            + "    @Tool(name = \"" + toolName + "\", value = \"test tool\")\n"
            + "    public String run() " + throwsClause + "{ " + body + " }\n"
            + "}\n";
    }
}
