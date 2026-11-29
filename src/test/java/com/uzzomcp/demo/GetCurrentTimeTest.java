package com.uzzomcp.demo;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Verifies the demo tool on its own, with no security policy and a local stand-in for the
 * time service (tools/US-000003).
 */
class GetCurrentTimeTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void time_is_read_from_the_url() throws IOException {
        String url = serve(200, "{\"datetime\":\"2026-11-29T07:40:12.123456+01:00\",\"timezone\":\"Etc/UTC\"}");

        then(new GetCurrentTime(url).getCurrentTime()).isEqualTo("2026-11-29T07:40:12.123456+01:00");
    }

    @Test
    void unreachable_time_service_fails_naming_the_connection_problem() throws IOException {
        String closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = "http://localhost:" + socket.getLocalPort() + "/time";
        }

        thenThrownBy(() -> new GetCurrentTime(closedPort).getCurrentTime())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("unreachable")
            .hasMessageContaining(closedPort);
    }

    @Test
    void response_that_is_not_a_time_fails_as_unexpected() throws IOException {
        String url = serve(200, "this is not a time");

        thenThrownBy(() -> new GetCurrentTime(url).getCurrentTime())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("unexpected response");
    }

    @Test
    void error_status_fails_as_unexpected() throws IOException {
        String url = serve(500, "oops");

        thenThrownBy(() -> new GetCurrentTime(url).getCurrentTime())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("unexpected response")
            .hasMessageContaining("500");
    }

    private String serve(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/time", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://localhost:" + server.getAddress().getPort() + "/time";
    }
}
