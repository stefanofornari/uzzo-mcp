package ste.uzzo.mcp.client;

/** Discovery could not be carried out, for example because multicast is not available. */
public class DiscoveryException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DiscoveryException(String message) {
        super(message);
    }

    public DiscoveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
