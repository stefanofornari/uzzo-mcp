package ste.uzzo.mcp.server.sandbox;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** Every grant has a limited lifetime and belongs to one session (sandbox/US-000023). */
class GrantStoreTest {

    private static final String DIR = "fs:r:/home/ste/projects/viber";

    private final MutableClock clock = new MutableClock("2026-12-03T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(clock, sessions);

    @Test
    void an_ask_grant_is_kept_but_allows_nothing_by_itself() {
        grants.add("S1", DIR, Lifetime.ASK);

        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, DIR)).isEmpty();
        }
    }

    @Test
    void an_ask_grant_ends_with_its_session() {
        Grant ask = grants.add("S1", DIR, Lifetime.ASK);

        then(ask.lifetime()).isEqualTo(Lifetime.ASK);
        sessions.end("S1");
        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, DIR)).isEmpty();
        }
    }

    @Test
    void a_session_grant_covers_every_call_of_the_session() {
        grants.add("S1", DIR, Lifetime.SESSION);

        try (CallContext one = CallContext.begin("S1", null, "c1")) {
            then(grants.find(one, DIR)).isPresent();
        }
        try (CallContext two = CallContext.begin("S1", null, "c2")) {
            then(grants.find(two, DIR)).isPresent();
        }
    }

    @Test
    void a_session_grant_ends_with_the_session() {
        grants.add("S1", DIR, Lifetime.SESSION);

        sessions.end("S1");

        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, DIR)).isEmpty();
        }
    }

    @Test
    void a_session_grant_ends_when_the_session_is_idle_and_does_not_come_back_with_the_session() {
        grants.add("S1", DIR, Lifetime.SESSION);

        clock.advance(Duration.ofMinutes(31));

        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, DIR)).isEmpty();
            sessions.touch("S1"); // the same id used again is a new start: nothing is granted
            then(grants.find(call, DIR)).isEmpty();
        }
    }

    @Test
    void a_timed_grant_expires() {
        grants.add("S1", DIR, Lifetime.DURATION, Duration.ofMinutes(10));

        clock.advance(Duration.ofMinutes(9));
        sessions.touch("S1"); // the session is in use, only the grant has a limit
        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, DIR)).isPresent();
            clock.advance(Duration.ofMinutes(2));
            sessions.touch("S1");
            then(grants.find(call, DIR)).isEmpty();
        }
    }

    @Test
    void an_expired_timed_grant_is_found_as_expired_until_the_session_ends() {
        grants.add("S1", DIR, Lifetime.DURATION, Duration.ofMinutes(10));
        grants.add("S1", DIR + "2", Lifetime.SESSION);

        clock.advance(Duration.ofMinutes(11));
        sessions.touch("S1");
        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.findExpired(call, g -> g.resource().equals(DIR))).isPresent();
            then(grants.findExpired(call, g -> g.resource().equals(DIR + "2"))).isEmpty();
            then(grants.find(call, DIR)).isEmpty();
        }

        sessions.end("S1");
        sessions.touch("S1");
        try (CallContext call = CallContext.begin("S1", null, "c2")) {
            then(grants.findExpired(call, g -> true)).isEmpty();
        }
    }

    @Test
    void a_renewed_grant_replaces_the_expired_one() {
        grants.add("S1", DIR, Lifetime.DURATION, Duration.ofMinutes(10));
        clock.advance(Duration.ofMinutes(11));
        sessions.touch("S1");

        grants.renew("S1", DIR, Lifetime.SESSION, null);

        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, DIR)).isPresent();
            then(grants.findExpired(call, g -> true)).isEmpty();
        }
    }

    @Test
    void nothing_is_renewed_in_a_session_that_has_ended() {
        grants.add("S1", DIR, Lifetime.DURATION, Duration.ofMinutes(10));
        clock.advance(Duration.ofMinutes(41)); // idle for longer than the idle timeout

        grants.renew("S1", DIR, Lifetime.SESSION, null);

        sessions.touch("S1");
        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, DIR)).isEmpty();
        }
    }

    @Test
    void a_timed_grant_without_a_duration_lasts_ten_minutes() {
        Grant grant = grants.add("S1", DIR, Lifetime.DURATION);

        then(grant.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(10)));
    }

    @Test
    void a_grant_has_to_have_a_limited_lifetime() {
        thenThrownBy(() -> grants.add("S1", DIR, null)).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> grants.add("S1", DIR, Lifetime.DURATION, Duration.ZERO))
            .isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> grants.add("S1", DIR, Lifetime.DURATION, Duration.ofMinutes(-1)))
            .isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> grants.add("S1", DIR, Lifetime.DURATION, Duration.ofHours(24).plusSeconds(1)))
            .isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> grants.add("S1", DIR, Lifetime.DURATION, Duration.ofSeconds(Long.MAX_VALUE)))
            .isInstanceOf(IllegalArgumentException.class);

        then(grants.add("S1", DIR, Lifetime.DURATION, Duration.ofHours(24)).lifetime()).isEqualTo(Lifetime.DURATION);
    }

    @Test
    void a_grant_is_not_shared_between_sessions() {
        grants.add("S1", DIR, Lifetime.SESSION);
        sessions.touch("S2");

        try (CallContext other = CallContext.begin("S2", null, "c1")) {
            then(grants.find(other, DIR)).isEmpty();
        }
    }

    @Test
    void only_the_granted_resource_is_found() {
        grants.add("S1", DIR, Lifetime.SESSION);

        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(grants.find(call, "fs:r:/etc")).isEmpty();
        }
    }

    @Test
    void a_call_outside_a_session_finds_nothing() {
        grants.add("S1", DIR, Lifetime.SESSION);

        try (CallContext call = CallContext.begin(null, null, "c1")) {
            then(grants.find(call, DIR)).isEmpty();
        }
        then(grants.find(null, DIR)).isEmpty();
    }

    @Test
    void a_grant_does_not_survive_a_new_store() {
        grants.add("S1", DIR, Lifetime.SESSION);

        GrantStore restarted = new GrantStore(clock, new SessionRegistry(clock, Duration.ofMinutes(30)));

        try (CallContext call = CallContext.begin("S1", null, "c1")) {
            then(restarted.find(call, DIR)).isEmpty();
        }
    }
}
