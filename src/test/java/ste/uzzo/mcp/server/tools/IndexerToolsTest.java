package ste.uzzo.mcp.server.tools;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import ste.uzzo.kb.indexer.embedding.EmbeddingGenerator;
import ste.uzzo.kb.indexer.embedding.LangChain4jEmbeddingGenerator;
import ste.uzzo.mcp.server.approval.Decision;
import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.indexer.ProjectIndexes;
import ste.uzzo.mcp.server.sandbox.ActiveGrants;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.uzzo.mcp.server.sandbox.SandboxInstaller;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.uzzo.mcp.server.sandbox.ToolGrants;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * The indexer tools of uzzo-llm on the index of the project, under the sandbox and the grants file
 * shipped with the server (indexer/US-000048).
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class IndexerToolsTest {

    private static final Path TOOLS_JAR = Path.of("target/test-tools/uzzo-llm-tools.jar");
    private static final Path SHIPPED_GRANTS = Path.of("src/main/dist/config/tool-grants.json");
    private static final String ID = "7a84b3ea-eddb-11f1-ae82-976b6c1f3868";
    private static final int WAIT = 120;

    private static EmbeddingGenerator model;

    @TempDir
    Path work;

    private Path project;
    private Path tools;
    private SessionRegistry sessions;
    private AgentRegistration registration;
    private ProjectIndexes indexes;
    private Map<String, ToolCallback> callbacks;

    @BeforeAll
    static void loadTheModel() {
        model = new LangChain4jEmbeddingGenerator();
    }

    @AfterAll
    static void forgetTheModel() {
        model = null;
    }

    @BeforeEach
    void setup() throws Exception {
        project = Files.createDirectories(work.resolve("viber")).toRealPath();
        Files.writeString(project.resolve("Refunds.java"), """
            package shop;

            /** Handles the money that goes back to customers. */
            public class Refunds {
                /** Computes the amount returned to a customer who sends an item back. */
                public int calculateRefund(int price, int days) {
                    return days > 30 ? 0 : price;
                }
            }
            """);
        tools = Files.createDirectories(work.resolve("tools"));
        Files.copy(TOOLS_JAR, tools.resolve("uzzo-llm-tools.jar"));

        Clock clock = Clock.systemUTC();
        sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
        GrantStore store = new GrantStore(clock, sessions);
        registration = new AgentRegistration(request -> Decisions.all(request, Decision.granted(Lifetime.SESSION)), store, sessions);
        indexes = new ProjectIndexes(() -> model, Duration.ofMillis(100));
        indexes.listenTo(registration);
        callbacks = new ToolJarLoader(tools, sessions, registration, name -> java.util.Optional.empty(), indexes).load().stream()
            .collect(Collectors.toMap(callback -> callback.getToolDefinition().name(), callback -> callback));

        new SandboxInstaller().install();
        ActiveGrants.use(store);
        ActiveGrants.useToolGrants(ToolGrants.load(SHIPPED_GRANTS));
    }

    @AfterEach
    void teardown() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
        indexes.close();
    }

    private void register(String session, String... grants) throws Exception {
        sessions.touch(session);
        registration.register(session, "UzzoCoder", ID, project.toString(), List.of(grants));
        indexes.open(project).scanned().get(WAIT, TimeUnit.SECONDS);
    }

    private void registerWithTheGrants(String session) throws Exception {
        register(session, "fs:r:" + project, "fs:rw:" + project.resolve(".uzzo-index"));
    }

    private String call(String session, String tool, String arguments) {
        McpSyncServerExchange exchange = org.mockito.Mockito.mock(McpSyncServerExchange.class);
        org.mockito.Mockito.when(exchange.sessionId()).thenReturn(session);
        ToolContext context = new ToolContext(Map.of(McpToolUtils.TOOL_CONTEXT_MCP_EXCHANGE_KEY, exchange));
        return callbacks.get(tool).call(arguments, context);
    }

    private static String idOf(String hits, String containing) {
        return Stream.of(hits.split("\"id\":\"")).skip(1).map(part -> part.substring(0, part.indexOf('"')))
            .filter(id -> id.contains(containing)).findFirst().orElseThrow();
    }

    @Test
    void the_tools_are_listed_with_their_parameters() {
        then(callbacks.keySet()).contains("Search", "FetchSnippet", "Outline", "Neighbors", "RepoMap", "AddSummary", "IndexFile");
        then(callbacks.get("Search").getToolDefinition().inputSchema()).contains("query").contains("maxResults");
        then(callbacks.get("AddSummary").getToolDefinition().inputSchema()).contains("keywords").contains("responsibilities");
    }

    @Test
    void search_then_read_only_the_snippet() throws Exception {
        registerWithTheGrants("S1");

        String hits = call("S1", "Search", "{\"query\":\"calculateRefund\",\"maxResults\":5}");
        String snippet = call("S1", "FetchSnippet", "{\"id\":\"" + idOf(hits, "calculateRefund") + "\"}");

        then(hits).contains("Refunds.java").doesNotContain("days > 30");
        then(snippet).contains("calculateRefund").contains("days > 30");
    }

    @Test
    void search_by_meaning() throws Exception {
        registerWithTheGrants("S1");

        call("S1", "AddSummary", "{\"id\":\"sym:Refunds.java#shop.Refunds\",\"summary\":\"Money that goes back to customers\","
            + "\"keywords\":[],\"responsibilities\":[]}");

        String hits = call("S1", "Search", "{\"query\":\"reimbursing a purchaser for returned merchandise\",\"maxResults\":5}");

        then(hits).contains("shop.Refunds");
    }

    @Test
    void summaries_are_kept_for_the_other_sessions_of_the_project() throws Exception {
        registerWithTheGrants("S1");

        call("S1", "AddSummary", "{\"id\":\"file:Refunds.java\",\"summary\":\"Chargeback rules\",\"keywords\":[\"zebracorn\"],\"responsibilities\":[\"decide\"]}");
        registerWithTheGrants("S2");

        then(call("S2", "Search", "{\"query\":\"zebracorn\",\"maxResults\":5}")).contains("Refunds.java");
        then(call("S2", "RepoMap", "{\"directory\":\".\"}")).contains("Chargeback rules");
    }

    @Test
    void an_edited_file_is_searchable_at_once() throws Exception {
        registerWithTheGrants("S1");
        Files.writeString(project.resolve("Invoices.java"), "package shop; public class Invoices { public void quokkaSettle() {} }");

        then(call("S1", "IndexFile", "{\"path\":\"Invoices.java\"}")).isIn("INDEXED", "UNCHANGED");
        then(call("S1", "Search", "{\"query\":\"quokkaSettle\",\"maxResults\":5}")).contains("Invoices.java");
    }

    @Test
    void no_result_is_a_message() throws Exception {
        registerWithTheGrants("S1");

        then(call("S1", "Search", "{\"query\":\"nonexistentxyzzy\",\"maxResults\":5}")).startsWith("No document found");
    }

    @Test
    void an_unknown_id_is_a_tool_error_with_a_readable_message() throws Exception {
        registerWithTheGrants("S1");

        thenThrownBy(() -> call("S1", "FetchSnippet", "{\"id\":\"sym:nothing\"}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("no document with id sym:nothing")
            .hasMessageNotContaining("\tat ");
    }

    @Test
    void a_session_that_did_not_register_has_no_project() {
        thenThrownBy(() -> call("S9", "Search", "{\"query\":\"Refunds\",\"maxResults\":5}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("register");
    }

    @Test
    void read_access_to_the_project_is_enough_for_the_tools_that_only_read() throws Exception {
        register("S1", "fs:r:" + project);

        String hits = call("S1", "Search", "{\"query\":\"calculateRefund\",\"maxResults\":5}");
        String id = idOf(hits, "calculateRefund");

        then(call("S1", "FetchSnippet", "{\"id\":\"" + id + "\"}")).contains("days > 30");
        then(call("S1", "Outline", "{\"path\":\"Refunds.java\"}")).contains("calculateRefund");
        then(call("S1", "Neighbors", "{\"id\":\"" + id + "\",\"direction\":\"callees\"}")).isNotBlank();
        then(call("S1", "RepoMap", "{\"directory\":\"\"}")).contains("Refunds.java");
    }

    @Test
    void without_the_read_grant_the_reads_are_denied() throws Exception {
        register("S1");

        thenThrownBy(() -> call("S1", "Outline", "{\"path\":\"Refunds.java\"}"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("denied");
        then(indexes.open(project).scanned()).isCompleted();
    }

    @Test
    void a_project_whose_index_is_locked_gets_a_tool_error_and_the_other_projects_are_not_affected() throws Exception {
        registerWithTheGrants("S1");
        Path locked = Files.createDirectories(work.resolve("locked").resolve(".uzzo-index"));
        Path lockedProject = locked.getParent().toRealPath();
        try (org.apache.lucene.index.IndexWriter other = new org.apache.lucene.index.IndexWriter(
                ste.uzzo.kb.indexer.pipeline.IndexDirectories.open(locked), new org.apache.lucene.index.IndexWriterConfig())) {
            sessions.touch("S2");
            then(registration.register("S2", "UzzoCoder", ID, lockedProject.toString(),
                List.of("fs:r:" + lockedProject)).grants()).hasSize(1);

            thenThrownBy(() -> call("S2", "Search", "{\"query\":\"Refunds\",\"maxResults\":5}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("locked by another process")
                .hasMessageNotContaining("\tat ").hasMessageNotContaining("\n");
            thenThrownBy(() -> call("S2", "IndexFile", "{\"path\":\"x.java\"}")).hasMessageContaining("locked by another process");
            then(registration.agent("S2")).isPresent();
            then(call("S1", "Search", "{\"query\":\"calculateRefund\",\"maxResults\":5}")).contains("Refunds.java");
        }
    }

    @Test
    void the_grants_entry_lists_exactly_the_system_properties_the_tool_declares() throws Exception {
        try (URLClassLoader loader = new URLClassLoader(new URL[] {TOOLS_JAR.toUri().toURL()}, getClass().getClassLoader())) {
            Class<?> type = Class.forName("ste.llm.tools.indexer.IndexerTools", false, loader);
            java.lang.annotation.Annotation resources = java.util.Arrays.stream(type.getAnnotations())
                .filter(annotation -> annotation.annotationType().getSimpleName().equals("ToolResources")).findFirst().orElseThrow();
            TreeSet<String> declared = new TreeSet<>();
            for (Object resource : (Object[]) resources.annotationType().getMethod("value").invoke(resources)) {
                Class<?> kind = resource.getClass().getInterfaces()[0];
                if (String.valueOf(kind.getMethod("type").invoke(resource)).equals("PROPERTIES")) {
                    declared.addAll(List.of((String[]) kind.getMethod("names").invoke(resource)));
                }
            }
            ToolGrants grants = ToolGrants.load(SHIPPED_GRANTS);
            String tool = "uzzo-llm-tools.jar!ste.llm.tools.indexer.IndexerTools";

            com.fasterxml.jackson.databind.JsonNode entry = com.fasterxml.jackson.databind.json.JsonMapper.builder()
                .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_JAVA_COMMENTS).build()
                .readTree(SHIPPED_GRANTS.toFile()).get(tool);
            TreeSet<String> listed = new TreeSet<>();
            entry.get("sysprops").get("r").forEach(name -> listed.add(name.asText()));

            then(declared).isNotEmpty().isEqualTo(listed);
            then(entry.get("sysprops").has("rw")).isFalse();
            then(grants.mayWrite(tool, "sysprops", declared.first())).isFalse();
            then(grants.mayExecute(tool, "jvm", "accessDeclaredMembers")).isTrue();
            then(grants.mayExecute(tool, "jvm", "modifyThread")).isTrue();
            then(grants.mayRead(tool, "varenv", "PATH")).isFalse();
        }
    }
}
