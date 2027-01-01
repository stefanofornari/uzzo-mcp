package ste.uzzo.mcp.server.tools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;

import ste.uzzo.mcp.server.approval.Decision;
import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.indexer.ProjectIndexes;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.uzzo.mcp.server.sandbox.ToolGrants;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * The distribution ships the Maven tool, its grants-file entry and the warning about it (server/US-000055).
 */
class ShippedMavenToolsTest {

    private static final Path TOOLS_JAR = Path.of("target/test-tools/uzzo-llm-tools.jar");
    private static final Path SHIPPED_GRANTS = Path.of("src/main/dist/config/tool-grants.json");
    private static final Path README = Path.of("README.md");
    private static final String MAVEN_TOOLS = "uzzo-llm-tools.jar!ste.llm.tools.maven.MavenTools";

    @TempDir
    Path work;

    @Test
    void the_tool_is_listed_by_the_server() throws Exception {
        Path tools = Files.createDirectories(work.resolve("tools"));
        Files.copy(TOOLS_JAR, tools.resolve("uzzo-llm-tools.jar"));
        SessionRegistry sessions = new SessionRegistry(Clock.systemUTC(), Duration.ofMinutes(30));
        AgentRegistration registration = new AgentRegistration(
            request -> Decisions.all(request, Decision.granted(Lifetime.SESSION)), new GrantStore(Clock.systemUTC(), sessions), sessions);
        try (ProjectIndexes indexes = new ProjectIndexes(() -> null, Duration.ofMillis(100))) {
            ToolJarLoader loader = new ToolJarLoader(tools, sessions, registration, name -> java.util.Optional.empty(), indexes);

            then(loader.load()).extracting(tool -> tool.getToolDefinition().name()).contains("Maven");
            then(loader.toolClasses()).contains(MAVEN_TOOLS);
        }
    }

    @Test
    void the_shipped_grants_file_enables_only_what_is_needed() throws Exception {
        ToolGrants grants = ToolGrants.load(SHIPPED_GRANTS); // the server would stop on an invalid file
        JsonNode entry = JsonMapper.builder().enable(JsonReadFeature.ALLOW_JAVA_COMMENTS).build()
            .readTree(SHIPPED_GRANTS.toFile()).get(MAVEN_TOOLS);

        then(entry).isNotNull();
        List<String> resources = new ArrayList<>();
        entry.fieldNames().forEachRemaining(resources::add);
        then(resources).containsExactlyInAnyOrder("jvm", "varenv");
        then(entry.get("jvm").toString()).isEqualTo("{\"e\":[\"processes\",\"enableContextClassLoaderOverride\",\"setContextClassLoader\"]}");
        then(entry.get("varenv").toString()).isEqualTo("{\"r\":[\"PATH\"]}");
        then(grants.mayExecute(MAVEN_TOOLS, "jvm", "processes")).isTrue();
        then(grants.mayExecute(MAVEN_TOOLS, "jvm", "enableContextClassLoaderOverride")).isTrue();
        then(grants.mayExecute(MAVEN_TOOLS, "jvm", "setContextClassLoader")).isTrue();
        then(grants.mayRead(MAVEN_TOOLS, "varenv", "PATH")).isTrue();
    }

    @Test
    void the_warning_is_documented() throws Exception {
        String readme = Files.readString(README);
        String grantsFile = Files.readString(SHIPPED_GRANTS);

        then(readme).contains("## The Maven tool").contains("outside the sandbox").contains("process:e:mvn");
        then(grantsFile).contains("outside the sandbox").contains("process:e:mvn");
        then(grantsFile.indexOf("outside the sandbox")).isLessThan(grantsFile.indexOf(MAVEN_TOOLS));
    }

    @Test
    void the_shipped_grants_file_lets_the_git_tools_start_common_pool_workers() throws Exception {
        String git = "uzzo-llm-tools.jar!ste.llm.tools.jgit.GitTools";
        ToolGrants grants = ToolGrants.load(SHIPPED_GRANTS);

        then(grants.mayExecute(git, "jvm", "enableContextClassLoaderOverride")).isTrue();
        then(grants.mayExecute(git, "jvm", "setContextClassLoader")).isTrue();
        then(grants.mayExecute(git, "jvm", "shutdownHooks")).isFalse();
    }
}
