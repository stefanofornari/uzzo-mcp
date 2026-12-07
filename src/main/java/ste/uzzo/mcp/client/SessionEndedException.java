package ste.uzzo.mcp.client;

/**
 * The MCP session of a provider has ended (discovery/US-000032). It has no cause on purpose,
 * as {@link ServerUnavailableException}: LangChain4j hands its message to the model as the tool error.
 */
public class SessionEndedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public SessionEndedException(String message) {
        super(message);
    }
}
