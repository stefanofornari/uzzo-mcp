package ste.uzzo.mcp.client;

/**
 * The server refused a request of the library, for example a malformed grant or an unknown
 * session (discovery/US-000031). The message is the one of the server.
 */
public class ServerRequestException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ServerRequestException(String message) {
        super(message);
    }
}
