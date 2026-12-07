package ste.uzzo.mcp.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * Logs the port the server really listens on.
 * <p>
 * The port is usually random (see {@code server.port} in {@code application.properties}),
 * so the log is how an administrator, and a client without discovery, learns it.
 */
@Component
final class ServerPortLogger implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger LOG = LoggerFactory.getLogger(ServerPortLogger.class);

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        String port = event.getApplicationContext().getEnvironment().getProperty("local.server.port");
        LOG.info("MCP server listening on port {}", port);
    }
}
