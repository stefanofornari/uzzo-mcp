package ste.uzzo.mcp.server;

import java.util.function.Consumer;

/**
 * Starts the server: the sandbox first, then the application.
 * <p>
 * The order is the point: no Spring context exists, and so no tool jar is loaded, before
 * the sandbox is in place, and when the sandbox cannot be installed the server is not started.
 */
final class ServerStarter {

    private final Runnable sandbox;
    private final Consumer<String[]> server;

    ServerStarter(Runnable sandbox, Consumer<String[]> server) {
        this.sandbox = sandbox;
        this.server = server;
    }

    void start(String[] arguments) {
        sandbox.run();
        server.accept(arguments);
    }
}
