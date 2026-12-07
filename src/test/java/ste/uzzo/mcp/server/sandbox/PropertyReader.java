package ste.uzzo.mcp.server.sandbox;

/** Server-side class that a test tool calls to read a system property: the permission is its own, the tool is only on the stack. */
public final class PropertyReader {

    private PropertyReader() {
    }

    public static String read(String name) {
        return System.getProperty(name);
    }
}
