package ste.uzzo.mcp.server.tools;

import java.nio.file.Path;
import java.util.List;

import ste.uzzo.mcp.server.approval.AgentApprover;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.ActiveGrants;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.uzzo.mcp.server.sandbox.ToolGrants;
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

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ToolsConfiguration.class);

    @Bean
    ToolCallbackProvider toolJarsCallbackProvider(@Value("${uzzo.tools.dir:tools}") String toolsDirectory,
            SessionRegistry sessions, AgentRegistration agents, DotEnv toolsDotEnv, ToolGrants toolGrants,
            ste.uzzo.mcp.server.indexer.ProjectIndexes indexes) {
        ActiveGrants.protect(Path.of(""), Path.of(toolsDirectory)); // the server's folders, out of every tool's reach (sandbox/US-000038)
        ToolJarLoader loader = new ToolJarLoader(Path.of(toolsDirectory), sessions, agents, toolsDotEnv, indexes);
        List<ToolCallback> tools = loader.load();
        toolGrants.tools().stream().filter(tool -> !loader.toolClasses().contains(tool)).sorted()
            .forEach(tool -> LOG.warn("The tool grants file has an entry for {}, which no jar of {} holds", tool, toolsDirectory));
        return () -> tools.toArray(new ToolCallback[0]);
    }

    /**
     * What the administrator approved for each tool, read once now, before any tool code runs
     * (sandbox/US-000039); an invalid file stops the server.
     */
    @Bean
    ToolGrants toolGrants(@Value("${uzzo.tools.grants-file:config/tool-grants.json}") String file) {
        ToolGrants grants = ToolGrants.load(Path.of(file));
        ActiveGrants.useToolGrants(grants); // the SecurityManager, installed before Spring, finds them here
        return grants;
    }

    /** What the tools can read as configuration; created now, with no tool on the stack (tools/US-000028). */
    @Bean
    DotEnv toolsDotEnv() {
        return new ToolsDotEnv();
    }

    @Bean
    AgentRegistration agentRegistration(AgentApprover approver, GrantStore grants, SessionRegistry sessions) {
        AgentRegistration registration = new AgentRegistration(approver, grants, sessions);
        // the Maven a session may start: mvnw in its agent's base directory, or mvn on the PATH (sandbox/US-000054)
        ActiveGrants.useMavenExecutables(ste.uzzo.mcp.server.sandbox.MavenExecutables.of(
            session -> registration.agent(session).map(AgentRegistration.Agent::baseDirectory)));
        return registration;
    }

    /** The indexes of the projects of the registered agents; nothing is opened until an agent registers (indexer/US-000049). */
    @Bean
    ste.uzzo.mcp.server.indexer.ProjectIndexes projectIndexes(AgentRegistration registration) {
        ste.uzzo.mcp.server.indexer.ProjectIndexes indexes = new ste.uzzo.mcp.server.indexer.ProjectIndexes(
            ste.uzzo.kb.indexer.embedding.LangChain4jEmbeddingGenerator::new, java.time.Duration.ofSeconds(2));
        indexes.listenTo(registration);
        return indexes;
    }

    /** The tool of the server that registers an agent (tools/US-000026). */
    @Bean
    ToolCallbackProvider registerAgentCallbackProvider(AgentRegistration registration) {
        ToolCallback[] tools = {new RegisterAgentCallback(registration)};
        return () -> tools;
    }
}
