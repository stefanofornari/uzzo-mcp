package ste.uzzo.mcp.client;

/** The MCP client could not connect to a server (discovery/US-000016). */
public class ServerConnectionException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ServerConnectionException(String message, Throwable cause) {
        super(message, cause);
    }
}
