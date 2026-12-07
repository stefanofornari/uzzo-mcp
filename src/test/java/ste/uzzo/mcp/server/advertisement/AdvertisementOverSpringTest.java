package ste.uzzo.mcp.server.advertisement;

import java.net.ServerSocket;
import javax.jmdns.JmDNS;
import javax.jmdns.ServiceInfo;

import ste.uzzo.mcp.MdnsTestSupport;
import ste.uzzo.mcp.server.UzzoMcpApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.BDDAssertions.then;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The whole server advertises the port it really listens on, random or explicit, and
 * withdraws it when it stops (transport/US-000011). Skipped without multicast.
 */
class AdvertisementOverSpringTest {

    private JmDNS client;

    @BeforeEach
    void startClient() throws Exception {
        assumeTrue(Network.hasMulticast(), "no multicast-capable network interface");
        client = MdnsTestSupport.create();
    }

    @AfterEach
    void stopClient() throws Exception {
        if (client != null) {
            client.close();
        }
    }

    @Test
    void random_port_is_advertised_and_withdrawn_when_the_server_stops() throws Exception {
        int port;
        try (ConfigurableApplicationContext context = run("--server.port=0")) {
            port = Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));

            ServiceInfo[] found = Network.waitForPort(client, port, 1, 10);
            then(found).hasSize(1);
            then(found[0].getInet4Addresses()).hasSize(1);
            then(found[0].getInet4Addresses()[0].getHostAddress()).isEqualTo("127.0.0.1");
            then(found[0].getPropertyString("path")).isEqualTo("/mcp");
            then(found[0].getPropertyString("version")).isNotBlank();
        }

        then(Network.waitForPort(client, port, 0, 10)).isEmpty();
    }

    @Test
    void explicit_port_is_advertised() throws Exception {
        int port = freePort();

        try (ConfigurableApplicationContext context = run("--server.port=" + port)) {
            then(Network.waitForPort(client, port, 1, 10)).hasSize(1);
        }
    }

    private static ConfigurableApplicationContext run(String portOption) {
        return new SpringApplicationBuilder(UzzoMcpApplication.class, LoopbackAdvertisementTestConfiguration.class)
            .run(portOption, "--uzzo.tools.dir=target/no-such-tools-dir");
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
