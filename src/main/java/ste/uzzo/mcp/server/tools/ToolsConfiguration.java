package ste.uzzo.mcp.server.tools;

import java.nio.file.Path;
import java.util.List;

import ste.uzzo.mcp.server.approval.AgentApprover;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.ActiveGrants;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import ste.lazyjava.dotenv.DotEnv;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the tools found in the tools directory with Spring AI MCP.
 * <p>
 * The directory is {@code uzzo.tools.dir}, {@code ./tools} by default. The jars are read
 * once, at startup.
 */
@Configuration(proxyBeanMethods = false)
class ToolsConfiguration {

    @Bean
    ToolCallbackProvider toolJarsCallbackProvider(@Value("${uzzo.tools.dir:tools}") String toolsDirectory,
            SessionRegistry sessions, AgentRegistration agents, DotEnv toolsDotEnv) {
        ActiveGrants.protect(Path.of(""), Path.of(toolsDirectory)); // the server's folders, out of every tool's reach (sandbox/US-000038)
        List<ToolCallback> tools = new ToolJarLoader(Path.of(toolsDirectory), sessions, agents, toolsDotEnv).load();
        return () -> tools.toArray(new ToolCallback[0]);
    }

    /** What the tools can read as configuration; created now, with no tool on the stack (tools/US-000028). */
    @Bean
    DotEnv toolsDotEnv() {
        return new ToolsDotEnv();
    }

    @Bean
    AgentRegistration agentRegistration(AgentApprover approver, GrantStore grants, SessionRegistry sessions) {
        return new AgentRegistration(approver, grants, sessions);
    }

    /** The tool of the server that registers an agent (tools/US-000026). */
    @Bean
    ToolCallbackProvider registerAgentCallbackProvider(AgentRegistration registration) {
        ToolCallback[] tools = {new RegisterAgentCallback(registration)};
        return () -> tools;
    }
}
