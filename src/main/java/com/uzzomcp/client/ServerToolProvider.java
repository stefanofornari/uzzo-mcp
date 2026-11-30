package com.uzzomcp.client;

import java.net.URI;
import java.time.Duration;

import dev.langchain4j.exception.ToolExecutionException;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.service.tool.ToolExecutionResult;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;

/**
 * The tools of one UzzoMCP server for a LangChain4j service (discovery/US-000017):
 * {@code AiServices.builder(...).toolProvider(ServerToolProvider.discover())}.
 * <p>
 * It wraps LangChain4j's {@link McpToolProvider} over the MCP client of {@link McpClients}.
 * It does not reconnect or retry: when the server is gone a tool call fails with an error
 * naming the endpoint, which LangChain4j reports to the model as a tool error, and the
 * developer builds a new provider (which discovers again). A tool error reported by the server,
 * including a sandbox denial, is passed on unchanged. Closing the provider closes its client.
 */
public final class ServerToolProvider implements ToolProvider, AutoCloseable {

    private final McpClient client;
    private final McpToolProvider delegate;
    private final URI endpoint;

    private ServerToolProvider(McpClient client, URI endpoint) {
        this.client = client;
        this.endpoint = endpoint;
        this.delegate = McpToolProvider.builder()
            .mcpClients(client)
            .failIfOneServerFails(true)
            .toolWrapper(executor -> new EndpointNaming(executor, endpoint))
            .build();
    }

    /** The tools of the server found first within {@link ServerDiscovery#DEFAULT_TIMEOUT}. */
    public static ServerToolProvider discover() {
        return discover(ServerDiscovery.DEFAULT_TIMEOUT);
    }

    /**
     * The tools of the server found first within {@code timeout}.
     *
     * @throws ServerNotFoundException if no server answers in time
     */
    public static ServerToolProvider discover(Duration timeout) {
        return of(ServerDiscovery.discoverAtLeastOne(timeout).get(0));
    }

    /** The tools of {@code server}, one chosen from {@link ServerDiscovery#discover(Duration)}. */
    public static ServerToolProvider of(DiscoveredServer server) {
        return of(server.endpoint());
    }

    /** The tools of the server at {@code url}, without discovery. */
    public static ServerToolProvider of(String url) {
        return of(URI.create(url));
    }

    /** The tools of the server at {@code endpoint}, without discovery. */
    public static ServerToolProvider of(URI endpoint) {
        return new ServerToolProvider(McpClients.connect(endpoint), endpoint);
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        try {
            return delegate.provideTools(request);
        } catch (RuntimeException e) {
            throw new ServerUnavailableException("The tools of the MCP server at " + endpoint
                + " cannot be listed: it may have stopped or moved to another port.");
        }
    }

    /** Closes the MCP client of this provider. */
    @Override
    public void close() throws Exception {
        client.close();
    }

    /** Turns a failure to reach the server into an error that names the endpoint. */
    private record EndpointNaming(ToolExecutor delegate, URI endpoint) implements ToolExecutor {

        @Override
        public String execute(ToolExecutionRequest request, Object memoryId) {
            try {
                return delegate.execute(request, memoryId);
            } catch (ToolExecutionException e) {
                throw unavailable(request, e);
            }
        }

        @Override
        public ToolExecutionResult executeWithContext(ToolExecutionRequest request, InvocationContext context) {
            try {
                return delegate.executeWithContext(request, context);
            } catch (ToolExecutionException e) {
                throw unavailable(request, e);
            }
        }

        private ServerUnavailableException unavailable(ToolExecutionRequest request, Throwable error) {
            Throwable root = error;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            String reason = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
            return new ServerUnavailableException("Tool " + request.name() + " failed: the MCP server at " + endpoint
                + " cannot be reached (" + reason + "). It may have stopped or moved to another port.");
        }
    }
}
