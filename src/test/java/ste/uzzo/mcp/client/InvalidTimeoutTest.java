package ste.uzzo.mcp.client;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** A timeout of zero or less is rejected at once, whatever the network (discovery/US-000015). */
class InvalidTimeoutTest {

    @Test
    void zero_timeout_is_rejected() {
        thenThrownBy(() -> ServerDiscovery.discover(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> ServerDiscovery.discoverAtLeastOne(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_timeout_is_rejected() {
        thenThrownBy(() -> ServerDiscovery.discover(Duration.ofSeconds(-1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missing_timeout_is_rejected() {
        thenThrownBy(() -> ServerDiscovery.discover(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
