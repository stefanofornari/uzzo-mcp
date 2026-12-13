package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Path;

/** The tool grants file cannot be trusted: the server does not start (sandbox/US-000039). */
public final class ToolGrantsException extends RuntimeException {

    public ToolGrantsException(Path file, String problem) {
        super("Invalid tool grants file " + file + ": " + problem);
    }

    public ToolGrantsException(Path file, String problem, Throwable cause) {
        super("Invalid tool grants file " + file + ": " + problem, cause);
    }
}
