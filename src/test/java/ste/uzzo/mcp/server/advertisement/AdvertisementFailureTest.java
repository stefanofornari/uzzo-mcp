package ste.uzzo.mcp.server.advertisement;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenCode;

/**
 * The server runs when it cannot advertise itself (transport/US-000012). The failure is
 * made by a {@link JmDnsFactory} that fails, as a machine without multicast would.
 */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.main.allow-bean-definition-overriding=true"
)
class AdvertisementFailureTest {

    @TestConfiguration
    static class FailingAdvertisement {
        @Bean
        @Primary
        JmDnsFactory jmDnsFactory() {
            return hostName -> {
                throw new IOException("no multicast-capable network interface");
            };
        }
    }

    @Value("${local.server.port}")
    private int port;

    @Test
    void server_starts_and_warns_that_it_is_not_advertised(CapturedOutput output) {
        then(output.getAll())
            .contains("The server is not advertised on the local network: java.io.IOException: no multicast-capable network interface")
            .contains("MCP server listening on port " + port);
    }

    @Test
    void warning_has_no_stack_trace_at_the_default_level(CapturedOutput output) {
        then(output.getAll()).doesNotContain("Advertisement failure");
    }

    @Test
    void endpoint_works_with_the_explicit_url() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString("""
                    {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"uzzo-mcp-test","version":"0.0.0"}}}
                    """))
                .build(),
            HttpResponse.BodyHandlers.ofString());

        then(response.statusCode()).isEqualTo(200);
    }

    @Test
    void advertiser_that_failed_stops_cleanly() {
        ServiceAdvertiser advertiser = new ServiceAdvertiser("/mcp", "1.0.0", hostName -> {
            throw new IOException("no multicast-capable network interface");
        });

        thenCode(() -> {
            advertiser.advertise(1234);
            advertiser.destroy();
        }).doesNotThrowAnyException();
    }
}
