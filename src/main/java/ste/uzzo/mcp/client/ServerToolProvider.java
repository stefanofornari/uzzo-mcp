package ste.uzzo.mcp.client;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import dev.langchain4j.exception.ToolExecutionException;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.mcp.client.McpApplicationErrorException;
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
 * including a sandbox denial, is passed on unchanged. Closing the provider ends its session and closes its client.
 */
public final class ServerToolProvider implements ToolProvider, AutoCloseable {

    private final McpClient client;
    private final McpToolProvider delegate;
    private final URI endpoint;
    private final ServerSession session;

    /** Connection factory for testing; when set, it is used instead of the real McpClients. */
    private static Supplier<McpClients.Connection> testConnectionFactory;

    private ServerToolProvider(McpClients.Connection connection, URI endpoint) {
        this.client = connection.client();
        this.endpoint = endpoint;
        this.session = new ServerSession(endpoint, connection.transport()::getMcpSessionId);
        this.delegate = McpToolProvider.builder()
            .mcpClients(client)
            .failIfOneServerFails(true)
            .toolWrapper(executor -> new EndpointNaming(executor, endpoint, session))
            .build();
    }

    /** Sets a test connection factory for the next {@code of} call, then clears it. */
    static void setTestConnectionFactory(Supplier<McpClients.Connection> factory) {
        testConnectionFactory = factory;
    }

    private static Supplier<McpClients.Connection> takeTestConnectionFactory() {
        Supplier<McpClients.Connection> f = testConnectionFactory;
        testConnectionFactory = null;
        return f;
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
        Supplier<McpClients.Connection> testFactory = takeTestConnectionFactory();
        if (testFactory != null) {
            return new ServerToolProvider(testFactory.get(), endpoint);
        }
        return new ServerToolProvider(McpClients.open(endpoint), endpoint);
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        session.requireActive();
        try {
            return delegate.provideTools(request);
        } catch (RuntimeException e) {
            throw new ServerUnavailableException("The tools of the MCP server at " + endpoint
                + " cannot be listed: it may have stopped or moved to another port.");
        }
    }

    /**
     * Registers the agent in the MCP session of this provider, before the model runs: the person
     * is asked once for the grants and what they decided is the result; a denial is a result,
     * not an exception (discovery/US-000031). A new registration replaces the previous one.
     *
     * @param id       the agent id, a UUID
     * @param basedir  the absolute base directory of the agent
     * @param grants   for example {@code fs:r:/home/ste/projects/viber}, {@code https:r:/} or {@code userinfo:r:/}
     * @throws ServerRequestException    if the server refuses the request, with its message
     * @throws ServerUnavailableException if the server cannot be reached
     * @throws SessionEndedException      after {@link #endSession()}
     */
    public RegistrationResult registerAgent(String name, String id, Path basedir, List<String> grants) {
        return session.register(name, id, basedir, grants);
    }

    /**
     * Ends the MCP session with the HTTP DELETE the specification defines: the server drops the
     * grants and the tool instances of the agent at once instead of at the expiry of the
     * session. Afterwards the provider is not usable: calls fail with a {@link SessionEndedException}
     * and nothing reconnects. Ending a session twice is not an error (discovery/US-000032).
     *
     * @throws ServerUnavailableException if the server cannot be reached
     */
    public void endSession() {
        session.end();
        closeClientQuietly();
    }

    /** Ends the session, if it is not ended, and closes the MCP client of this provider. */
    @Override
    public void close() throws Exception {
        try {
            session.end();
        } catch (RuntimeException e) {
            session.markEnded(); // the server is gone or refuses: the client is closed anyway
        }
        client.close();
    }

    /** The id of the MCP session, for the tests of this package. */
    String sessionId() {
        return session.id();
    }

    private void closeClientQuietly() {
        try {
            client.close();
        } catch (Exception e) {
            // the session is ended on the server: nothing else to do
        }
    }

    /** Turns a failure to reach the server into an error that names the endpoint. */
    private record EndpointNaming(ToolExecutor delegate, URI endpoint, ServerSession session) implements ToolExecutor {

        @Override
        public String execute(ToolExecutionRequest request, Object memoryId) {
            session.requireActive();
            try {
                return delegate.execute(request, memoryId);
            } catch (ToolExecutionException e) {
                throw classify(request, e);
            }
        }

        @Override
        public ToolExecutionResult executeWithContext(ToolExecutionRequest request, InvocationContext context) {
            session.requireActive();
            try {
                return delegate.executeWithContext(request, context);
            } catch (ToolExecutionException e) {
                throw classify(request, e);
            }
        }

        private RuntimeException classify(ToolExecutionRequest request, ToolExecutionException error) {
            return ServerToolProvider.classify(request, endpoint, error);
        }
    }

    /**
     * Only a failure to reach the server is {@link ServerUnavailableException}, which makes the
     * caller end the session; anything else the server or LangChain4j reports (a tool error
     * the server answered, invalid arguments, a JSON-RPC error, a timeout, an HTTP error
     * status) is returned as it is: it fails the call, the model sees the message and can
     * correct it, and the session stays open.
     * <p>
     * LangChain4j (langchain4j-mcp {@code DefaultMcpClient}/{@code ToolExecutionHelper})
     * reports:
     * <ul>
     * <li>a result with {@code isError: true}, such as a failed input validation:
     *     {@link McpApplicationErrorException}, or a {@link ToolExecutionException} with a
     *     message only when the server gave none;</li>
     * <li>a JSON-RPC error: a {@link ToolExecutionException} with the error code (invalid
     *     parameters are a {@code ToolArgumentsException}, not a ToolExecutionException, and
     *     never reach this method);</li>
     * <li>a failed transport: a {@link ToolExecutionException} whose cause is the transport
     *     error, an {@link java.io.IOException} when the connection is refused or lost, an
     *     {@code HttpException} when the server answered with an HTTP error status, an
     *     {@link IllegalStateException} when the transport is closed or failed.</li>
     * </ul>
     */
    static RuntimeException classify(ToolExecutionRequest request, URI endpoint, ToolExecutionException error) {
        Throwable lost = connectionFailure(error);
        if (lost == null) {
            return error;
        }
        String reason = lost.getMessage() == null ? lost.getClass().getSimpleName() : lost.getMessage();
        return new ServerUnavailableException("Tool " + request.name() + " failed: the MCP server at " + endpoint
            + " cannot be reached (" + reason + "). It may have stopped or moved to another port.");
    }

    /** The cause that shows the server cannot be reached, or {@code null} if the server answered. */
    private static Throwable connectionFailure(ToolExecutionException error) {
        if (error instanceof McpApplicationErrorException || error.errorCode() != null || causedByTimeout(error)) {
            return null;
        }
        for (Throwable t = error.getCause(); t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof McpApplicationErrorException) {
                return null;
            }
            if (t instanceof java.io.IOException
                || t instanceof dev.langchain4j.exception.HttpException http && http.statusCode() == 404
                || t instanceof IllegalStateException && isTransportFailure(t.getMessage())) {
                return t;
            }
        }
        return null;
    }

    /** The messages of the IllegalStateException LangChain4j fails a call with when its transport is gone. */
    private static boolean isTransportFailure(String message) {
        return message != null && (message.startsWith("Operation cancelled due to transport failure")
            || message.equals("MCP transport is closed") || message.equals("MCP client was closed"));
    }

    private static boolean causedByTimeout(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof java.util.concurrent.TimeoutException || t instanceof java.net.http.HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
