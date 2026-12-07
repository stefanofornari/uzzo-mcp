package ste.uzzo.mcp.server.sandbox;

/**
 * The sandbox cannot be put in place, so the server must not start.
 */
public final class SandboxInstallationException extends RuntimeException {

    public SandboxInstallationException(String message, Throwable cause) {
        super(message, cause);
    }
}
