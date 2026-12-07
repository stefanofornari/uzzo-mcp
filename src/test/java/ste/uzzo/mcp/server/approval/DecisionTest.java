package ste.uzzo.mcp.server.approval;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import ste.uzzo.mcp.server.sandbox.GrantDescription;
import ste.uzzo.mcp.server.sandbox.Lifetime;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** The answer of the person, and the words of the dialog (server/US-000027). */
class DecisionTest {

    @Test
    void a_grant_always_has_a_limit() {
        thenThrownBy(() -> new Decision(true, null, null)).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> Decision.grantedFor(Duration.ofHours(25))).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> Decision.grantedFor(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        then(Decision.grantedFor(Duration.ofHours(24)).duration()).isEqualTo(Duration.ofHours(24));
    }

    @Test
    void grants_are_described_in_plain_words() {
        then(GrantDescription.of("fs:ro:/tmp/x").text()).isEqualTo("Read files in /tmp/x");
        then(GrantDescription.of("fs:rw:/tmp/x").warning()).isNotNull();
        then(GrantDescription.of("https:r:/").text()).isEqualTo("Connect to any website over HTTPS");
        then(GrantDescription.of("http:rw:/").text()).contains("HTTP").contains("not encrypted");
        then(GrantDescription.of("weird").kind()).isEqualTo(GrantDescription.Kind.UNKNOWN);
    }
}
