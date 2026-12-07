package ste.uzzo.mcp.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;

class DiscoveredServerTest {

    @Test
    void endpoint_is_made_of_host_port_and_path() {
        then(new DiscoveredServer("s", "192.168.1.20", 4711, "/mcp", "1").endpoint().toString())
            .isEqualTo("http://192.168.1.20:4711/mcp");
    }

    @Test
    void path_without_a_leading_slash_gets_one() {
        then(new DiscoveredServer("s", "host", 80, "mcp", "").endpoint().toString()).isEqualTo("http://host:80/mcp");
    }

    @Test
    void ipv6_host_is_put_in_brackets() {
        then(new DiscoveredServer("s", "fe80::1", 80, "/mcp", "").endpoint().toString()).isEqualTo("http://[fe80::1]:80/mcp");
    }
}
