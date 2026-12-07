package ste.uzzo.mcp.demo;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Verifies the demo tool on its own, with no security policy and a local stand-in for the
 * address service (tools/US-000003).
 */
class GetPublicAddressTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void ipv4_address_is_read_from_the_url() throws IOException {
        String url = serve(200, "203.0.113.7\n");

        then(new GetPublicAddress(url).getPublicAddress()).isEqualTo("203.0.113.7");
    }

    @Test
    void ipv6_address_is_read_from_the_url() throws IOException {
        String url = serve(200, "2001:db8::1");

        then(new GetPublicAddress(url).getPublicAddress()).isEqualTo("2001:db8::1");
    }

    @Test
    void unreachable_address_service_fails_naming_the_connection_problem() throws IOException {
        String closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = "http://localhost:" + socket.getLocalPort() + "/ip";
        }

        thenThrownBy(() -> new GetPublicAddress(closedPort).getPublicAddress())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("unreachable")
            .hasMessageContaining(closedPort);
    }

    @ParameterizedTest
    @ValueSource(strings = {"this is not an address", "<html>blocked</html>", "999.1.1.1", "1.2.3", "example.com", ""})
    void response_that_is_not_an_address_fails_as_unexpected(String body) throws IOException {
        String url = serve(200, body);

        thenThrownBy(() -> new GetPublicAddress(url).getPublicAddress())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("unexpected response");
    }

    @Test
    void error_status_fails_as_unexpected() throws IOException {
        String url = serve(500, "203.0.113.7");

        thenThrownBy(() -> new GetPublicAddress(url).getPublicAddress())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("unexpected response")
            .hasMessageContaining("500");
    }

    private String serve(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/ip", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            // a zero length means "no body" for sendResponseHeaders
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
        return "http://localhost:" + server.getAddress().getPort() + "/ip";
    }
}
