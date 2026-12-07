package ste.uzzo.mcp.server.approval;

import java.util.List;

import org.junit.jupiter.api.Test;

import ste.uzzo.mcp.server.sandbox.Lifetime;

import static org.assertj.core.api.BDDAssertions.then;

/** One decision for each grant of a request (server/US-000033). */
class DecisionsTest {

    private static final GrantRequest REQUEST = new GrantRequest("A", "id", List.of("https:r:/", "fs:ro:/tmp"));

    @Test
    void the_same_decision_for_every_grant() {
        Decisions all = Decisions.all(REQUEST, Decision.granted(Lifetime.ASK));

        then(all.grants().size()).isEqualTo(2);
        then(all.get(1)).isEqualTo(Decision.granted(Lifetime.ASK));
    }

    @Test
    void denied_refuses_every_grant() {
        then(Decisions.denied(REQUEST).grants()).containsExactly(Decision.denied(), Decision.denied());
    }

    @Test
    void a_grant_the_answer_does_not_cover_is_denied() {
        then(new Decisions(List.of()).get(0).granted()).isFalse();
    }
}
