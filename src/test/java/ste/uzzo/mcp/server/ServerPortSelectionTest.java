package ste.uzzo.mcp.server;

import java.io.IOException;
import java.net.ServerSocket;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Verifies how the server picks its port (transport/US-000010).
 * <p>
 * Each test starts the real application with the same arguments an administrator
 * would pass on the command line.
 */
@ExtendWith(OutputCaptureExtension.class)
class ServerPortSelectionTest {

    private static final String PORT_PROPERTY = "local.server.port";

    @Test
    void random_free_port_is_used_and_logged_when_no_port_is_given(CapturedOutput output) {
        try (ConfigurableApplicationContext context = start()) {
            int port = portOf(context);

            then(port).isPositive().isNotEqualTo(8080);
            then(output.getAll()).contains("MCP server listening on port " + port);
        }
    }

    @Test
    void two_servers_without_a_port_listen_on_different_ports() {
        try (ConfigurableApplicationContext first = start();
             ConfigurableApplicationContext second = start()) {
            then(portOf(first)).isNotEqualTo(portOf(second));
        }
    }

    @Test
    void explicit_port_is_used_and_logged(CapturedOutput output) throws IOException {
        int free = findFreePort();

        try (ConfigurableApplicationContext context = start("--server.port=" + free)) {
            then(portOf(context)).isEqualTo(free);
            then(output.getAll()).contains("MCP server listening on port " + free);
        }
    }

    @Test
    void startup_fails_naming_the_port_when_the_explicit_port_is_in_use() throws IOException {
        try (ServerSocket occupied = new ServerSocket(0)) {
            int busy = occupied.getLocalPort();

            thenThrownBy(() -> start("--server.port=" + busy))
                .hasStackTraceContaining(String.valueOf(busy));
        }
    }

    private static ConfigurableApplicationContext start(String... args) {
        return SpringApplication.run(UzzoMcpApplication.class, args);
    }

    private static int portOf(ConfigurableApplicationContext context) {
        return Integer.parseInt(context.getEnvironment().getProperty(PORT_PROPERTY));
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
