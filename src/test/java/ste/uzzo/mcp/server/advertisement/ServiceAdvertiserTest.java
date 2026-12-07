package ste.uzzo.mcp.server.advertisement;

import javax.jmdns.JmDNS;
import javax.jmdns.ServiceInfo;

import ste.uzzo.mcp.MdnsTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The service is announced, with the right records, and withdrawn (transport/US-000011).
 * Skipped where the machine has no multicast-capable network interface.
 */
class ServiceAdvertiserTest {

    private JmDNS client;
    private ServiceAdvertiser first;
    private ServiceAdvertiser second;

    @BeforeEach
    void startClient() throws Exception {
        assumeTrue(Network.hasMulticast(), "no multicast-capable network interface");
        client = MdnsTestSupport.create();
    }

    @AfterEach
    void stop() throws Exception {
        if (first != null) {
            first.destroy();
        }
        if (second != null) {
            second.destroy();
        }
        if (client != null) {
            client.close();
        }
    }

    @Test
    void server_is_announced_with_its_port_and_the_endpoint_path_and_version() throws Exception {
        first = new ServiceAdvertiser("/mcp", "1.2.3", MdnsTestSupport::create);

        first.advertise(45871);

        ServiceInfo[] found = Network.waitForPort(client, 45871, 1, 10);
        then(found).hasSize(1);
        then(found[0].getName()).startsWith("uzzo-mcp-server");
        then(found[0].getInet4Addresses()).hasSize(1);
        then(found[0].getInet4Addresses()[0].getHostAddress()).isEqualTo("127.0.0.1");
        then(found[0].getPropertyString("path")).isEqualTo("/mcp");
        then(found[0].getPropertyString("version")).isEqualTo("1.2.3");
    }

    @Test
    void two_servers_are_announced_with_different_names_and_ports() throws Exception {
        first = new ServiceAdvertiser("/mcp", "1.0.0", MdnsTestSupport::create);
        second = new ServiceAdvertiser("/mcp", "1.0.0", MdnsTestSupport::create);

        // one after the other: two servers that probe the same instance name at the very same
        // moment make jmdns rename both, and the first can be missing for a while
        first.advertise(45872);
        ServiceInfo[] one = Network.waitForPort(client, 45872, 1, 10);
        second.advertise(45873);
        ServiceInfo[] two = Network.waitForPort(client, 45873, 1, 10);
        then(one).hasSize(1);
        then(two).hasSize(1);
        then(one[0].getName()).isNotEqualTo(two[0].getName());
    }

    @Test
    void announcement_is_withdrawn_at_shutdown() throws Exception {
        first = new ServiceAdvertiser("/mcp", "1.0.0", MdnsTestSupport::create);
        first.advertise(45874);
        then(Network.waitForPort(client, 45874, 1, 10)).hasSize(1);

        first.destroy();

        then(Network.waitForPort(client, 45874, 0, 10)).isEmpty();
    }
}
