package ste.uzzo.mcp.client;

import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.util.function.Function;

import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;

/**
 * Builds ready-to-use LangChain4j MCP clients for UzzoMCP servers (discovery/US-000016).
 * <p>
 * The client talks Streamable HTTP to the server's endpoint. Closing it is the caller's
 * responsibility. There is no authentication (the server has none in v1) and the helper
 * adds no reconnection: a server that restarted on another port needs a new client.
 */
public final class McpClients {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

    /** HTTP client builder factory for testing; when set, it is used instead of the default JDK client. */
    private static Function<URI, HttpClientBuilder> testHttpClientBuilderFactory;

    private McpClients() {
    }

    /** Sets a test HTTP client builder factory for the next {@code open} call, then clears it. */
    static void setTestHttpClientBuilderFactory(Function<URI, HttpClientBuilder> factory) {
        testHttpClientBuilderFactory = factory;
    }

    private static Function<URI, HttpClientBuilder> takeTestHttpClientBuilderFactory() {
        Function<URI, HttpClientBuilder> f = testHttpClientBuilderFactory;
        testHttpClientBuilderFactory = null;
        return f;
    }

    /** A client for the server found first within {@link ServerDiscovery#DEFAULT_TIMEOUT}. */
    public static McpClient connectToDiscovered() {
        return connectToDiscovered(ServerDiscovery.DEFAULT_TIMEOUT);
    }

    /**
     * A client for the server found first within {@code timeout}; to choose another one use
     * {@link ServerDiscovery#discover(Duration)} and {@link #connect(DiscoveredServer)}.
     *
     * @throws ServerNotFoundException   if no server answers in time
     * @throws ServerConnectionException if the server found cannot be reached
     */
    public static McpClient connectToDiscovered(Duration timeout) {
        return connect(ServerDiscovery.discoverAtLeastOne(timeout).get(0));
    }

    static McpClient connectToDiscovered(Duration timeout, InetAddress address) {
        return connect(ServerDiscovery.discoverAtLeastOne(timeout, address).get(0));
    }

    /** A client for {@code server}. */
    public static McpClient connect(DiscoveredServer server) {
        return connect(server.endpoint());
    }

    /** A client for the MCP endpoint at {@code url}, for example {@code http://localhost:8990/mcp}. */
    public static McpClient connect(String url) {
        try {
            return connect(URI.create(url));
        } catch (IllegalArgumentException e) {
            throw new ServerConnectionException("Not a valid server URL: " + url, e);
        }
    }

    /**
     * A client for the MCP endpoint {@code endpoint}.
     *
     * @throws ServerConnectionException if the server cannot be reached or does not answer as an MCP server
     */
    public static McpClient connect(URI endpoint) {
        return open(endpoint).client();
    }

    /** A client with the transport it talks through, which knows the id of its session. */
    record Connection(McpClient client, StreamableHttpMcpTransport transport) {
    }

    static Connection open(URI endpoint) {
        if (endpoint == null || endpoint.getScheme() == null || !endpoint.getScheme().startsWith("http")) {
            throw new ServerConnectionException("Not a valid server URL (http or https expected): " + endpoint, null);
        }

        StreamableHttpMcpTransport transport;
        Function<URI, HttpClientBuilder> testFactory = takeTestHttpClientBuilderFactory();
        if (testFactory != null) {
            HttpClientBuilder testBuilder = testFactory.apply(endpoint);
            transport = StreamableHttpMcpTransport.builder()
                .url(endpoint.toString())
                .httpClientBuilder(testBuilder)
                .build();
        } else {
            transport = StreamableHttpMcpTransport.builder()
                .url(endpoint.toString())
                .timeout(CONNECT_TIMEOUT)
                .build();
        }

        try {
            McpClient client = DefaultMcpClient.builder()
                .transport(transport)
                .clientName("uzzo-mcp-client")
                .initializationTimeout(CONNECT_TIMEOUT)
                .autoHealthCheck(false)
                .build();
            return new Connection(client, transport);
        } catch (RuntimeException e) {
            try {
                transport.close();
            } catch (Exception ignored) {
                // the failure to connect is the one to report
            }
            throw new ServerConnectionException("Cannot connect to the MCP server at " + endpoint + ": " + rootMessage(e), e);
        }
    }

    private static String rootMessage(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }
}
