package ste.uzzo.mcp.client;

/**
 * A tool call could not reach its server, for example because it was stopped
 * (discovery/US-000017). It has no cause on purpose: LangChain4j hands the message of an
 * exception without a cause to the model as the tool error, and the message names the endpoint.
 */
public class ServerUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ServerUnavailableException(String message) {
        super(message);
    }
}
