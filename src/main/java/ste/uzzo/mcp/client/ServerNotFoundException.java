package ste.uzzo.mcp.client;

/** No server answered within the timeout (discovery/US-000015). */
public class ServerNotFoundException extends DiscoveryException {

    private static final long serialVersionUID = 1L;

    public ServerNotFoundException(String message) {
        super(message);
    }
}
