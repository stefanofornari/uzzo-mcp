package com.uzzomcp.server.tools;

import java.nio.file.Path;
import java.util.List;

import com.uzzomcp.server.approval.AgentApprover;
import com.uzzomcp.server.sandbox.GrantStore;
import com.uzzomcp.server.sandbox.SessionRegistry;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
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
            SessionRegistry sessions, AgentRegistration agents) {
        List<ToolCallback> tools = new ToolJarLoader(Path.of(toolsDirectory), sessions, agents).load();
        return () -> tools.toArray(new ToolCallback[0]);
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
