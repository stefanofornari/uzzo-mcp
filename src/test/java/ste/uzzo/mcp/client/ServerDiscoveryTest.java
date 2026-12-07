package ste.uzzo.mcp.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.jmdns.JmDNS;
import javax.jmdns.ServiceInfo;

import ste.uzzo.mcp.MdnsTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Discovery of servers (discovery/US-000014) and its failure when none answers
 * (discovery/US-000015). The servers are advertised by test-owned JmDNS instances.
 * Skipped where the machine has no multicast-capable network interface.
 */
class ServerDiscoveryTest {

    private final List<JmDNS> advertisers = new ArrayList<>();

    @BeforeEach
    void needMulticast() {
        assumeTrue(MulticastNetwork.available(), "no multicast-capable network interface");
    }

    @AfterEach
    void stopAdvertisers() throws Exception {
        for (JmDNS advertiser : advertisers) {
            advertiser.close();
        }
    }

    @Test
    void server_is_found_with_host_port_path_and_version() throws Exception {
        advertise("uzzo-test-one", 46101, "/mcp");
        MulticastNetwork.awaitAdvertised(46101);

        List<DiscoveredServer> found = ofPort(ServerDiscovery.discover(Duration.ofSeconds(3), MdnsTestSupport.LOOPBACK), 46101);

        then(found).hasSize(1);
        then(found.get(0).host()).isEqualTo("127.0.0.1");
        then(found.get(0).path()).isEqualTo("/mcp");
        then(found.get(0).version()).isEqualTo("9.9.9");
        then(found.get(0).endpoint().toString()).isEqualTo("http://127.0.0.1:46101/mcp");
    }

    @Test
    void all_servers_are_found() throws Exception {
        advertise("uzzo-test-a", 46102, "/mcp");
        advertise("uzzo-test-b", 46103, "/other");
        MulticastNetwork.awaitAdvertised(46102, 46103);

        List<DiscoveredServer> found = ServerDiscovery.discover(Duration.ofSeconds(3), MdnsTestSupport.LOOPBACK);

        then(ofPort(found, 46102)).hasSize(1);
        then(ofPort(found, 46103)).hasSize(1);
        then(ofPort(found, 46103).get(0).path()).isEqualTo("/other");
    }

    @Test
    void services_of_another_type_are_ignored() throws Exception {
        JmDNS other = MdnsTestSupport.create("uzzo-test-other");
        advertisers.add(other);
        other.registerService(ServiceInfo.create("_ssh._tcp.local.", "not-mcp", 46104, 0, 0, Map.of("path", "/mcp")));

        then(ofPort(ServerDiscovery.discover(Duration.ofSeconds(3), MdnsTestSupport.LOOPBACK), 46104)).isEmpty();
    }

    @Test
    void custom_timeout_is_respected() {
        long start = System.nanoTime();

        ServerDiscovery.discover(Duration.ofSeconds(1), MdnsTestSupport.LOOPBACK);

        then(Duration.ofNanos(System.nanoTime() - start)).isBetween(Duration.ofMillis(900), Duration.ofSeconds(8));
    }

    @Test
    void default_timeout_is_used_when_none_is_given() {
        long start = System.nanoTime();

        ServerDiscovery.discover(ServerDiscovery.DEFAULT_TIMEOUT, MdnsTestSupport.LOOPBACK);

        then(Duration.ofNanos(System.nanoTime() - start)).isBetween(ServerDiscovery.DEFAULT_TIMEOUT.minusMillis(100), ServerDiscovery.DEFAULT_TIMEOUT.plusSeconds(6));
    }

    // ---------------------------------------------------------- US-000015

    @Test
    void asking_for_at_least_one_server_fails_after_the_timeout_when_none_is_advertised() {
        long start = System.nanoTime();

        thenThrownBy(() -> ServerDiscovery.discoverAtLeastOne(Duration.ofSeconds(2), MdnsTestSupport.LOOPBACK))
            .isInstanceOf(ServerNotFoundException.class)
            .hasMessageContaining("_mcp._tcp.local.")
            .hasMessageContaining("2000 ms")
            .hasMessageContaining("explicit URL");

        then(Duration.ofNanos(System.nanoTime() - start)).isBetween(Duration.ofMillis(1900), Duration.ofSeconds(9));
    }

    @Test
    void plain_discovery_returns_an_empty_result_without_error_when_none_is_advertised() {
        then(ofPort(ServerDiscovery.discover(Duration.ofSeconds(1), MdnsTestSupport.LOOPBACK), 46199)).isEmpty();
    }

    @Test
    void network_resources_are_released_after_a_failed_discovery() throws Exception {
        long before = jmdnsThreads();

        thenThrownBy(() -> ServerDiscovery.discoverAtLeastOne(Duration.ofSeconds(1), MdnsTestSupport.LOOPBACK)).isInstanceOf(ServerNotFoundException.class);

        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (jmdnsThreads() > before && System.nanoTime() < deadline) {
            Thread.sleep(100);
        }
        then(jmdnsThreads()).isLessThanOrEqualTo(before);
    }

    // --------------------------------------------------------------- helpers

    private void advertise(String hostLabel, int port, String path) throws Exception {
        JmDNS jmdns = MdnsTestSupport.create(hostLabel);
        advertisers.add(jmdns);
        jmdns.registerService(ServiceInfo.create(ServerDiscovery.SERVICE_TYPE, hostLabel, port, 0, 0,
            Map.of("path", path, "version", "9.9.9")));
    }

    private static List<DiscoveredServer> ofPort(List<DiscoveredServer> servers, int port) {
        return servers.stream().filter(server -> server.port() == port).toList();
    }

    private static long jmdnsThreads() {
        return Thread.getAllStackTraces().keySet().stream()
            .filter(Thread::isAlive)
            .filter(thread -> thread.getName().contains("JmDNS") || thread.getName().startsWith("SocketListener"))
            .count();
    }
}
