package ste.uzzo.mcp.client;

import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import ste.uzzo.mcp.MdnsTestSupport;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.mcp.client.McpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The MCP client helper (discovery/US-000016), against real servers. */
class McpClientsTest {

    @TempDir
    Path one;

    @TempDir
    Path two;

    @Test
    void client_from_an_explicit_url_is_connected_and_lists_the_tools() throws Exception {
        try (RunningServer server = RunningServer.start(one, "Echo");
             McpClient client = McpClients.connect(server.url())) {

            then(names(client.listTools())).containsExactlyInAnyOrder("register_agent", "Echo");
        }
    }

    @Test
    void client_can_call_a_tool() throws Exception {
        try (RunningServer server = RunningServer.start(one, "Echo");
             McpClient client = McpClients.connect(server.url())) {

            var result = client.executeTool(dev.langchain4j.agent.tool.ToolExecutionRequest.builder().name("Echo").arguments("{}").build());

            then(result.resultText()).isEqualTo("hello from the jar");
        }
    }

    @Test
    void unreachable_url_fails_with_an_error_naming_the_url() throws Exception {
        String url = "http://localhost:" + freePort() + "/mcp";

        thenThrownBy(() -> McpClients.connect(url))
            .isInstanceOf(ServerConnectionException.class)
            .hasMessageContaining(url);
    }

    @Test
    void invalid_urls_are_rejected_with_an_error_naming_them() {
        thenThrownBy(() -> McpClients.connect("not a url")).isInstanceOf(ServerConnectionException.class).hasMessageContaining("not a url");
        thenThrownBy(() -> McpClients.connect("ftp://localhost/mcp")).isInstanceOf(ServerConnectionException.class).hasMessageContaining("ftp://localhost/mcp");
    }

    // --------------------------------------------------- with discovery (multicast)

    @Test
    void client_from_a_discovered_server_is_connected() throws Exception {
        assumeTrue(MulticastNetwork.available(), "no multicast-capable network interface");

        try (RunningServer server = RunningServer.start(one, "Echo")) {
            MulticastNetwork.awaitAdvertised(server.port());

            try (McpClient client = McpClients.connectToDiscovered(Duration.ofSeconds(3), MdnsTestSupport.LOOPBACK)) {

                then(client.listTools()).isNotNull(); // some server was found and answers
            }
        }
    }

    @Test
    void client_for_the_server_the_caller_chose_among_several() throws Exception {
        assumeTrue(MulticastNetwork.available(), "no multicast-capable network interface");

        try (RunningServer first = RunningServer.start(one, "Echo");
             RunningServer second = RunningServer.start(two, "Other")) {
            MulticastNetwork.awaitAdvertised(first.port(), second.port());

            List<DiscoveredServer> found = ServerDiscovery.discover(Duration.ofSeconds(3), MdnsTestSupport.LOOPBACK);
            DiscoveredServer chosen = found.stream().filter(s -> s.port() == second.port()).findFirst().orElseThrow();
            then(found.stream().filter(s -> s.port() == first.port())).hasSize(1);

            try (McpClient client = McpClients.connect(chosen)) {
                then(names(client.listTools())).containsExactlyInAnyOrder("register_agent", "Other");
            }
        }
    }

    @Test
    void no_discovered_server_fails_with_the_discovery_error() {
        assumeTrue(MulticastNetwork.available(), "no multicast-capable network interface");
        assumeTrue(ServerDiscovery.discover(Duration.ofSeconds(1)).isEmpty(), "other servers are advertised");

        thenThrownBy(() -> McpClients.connectToDiscovered(Duration.ofSeconds(2))).isInstanceOf(ServerNotFoundException.class);
    }

    private static List<String> names(List<ToolSpecification> tools) {
        return tools.stream().map(ToolSpecification::name).toList();
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
