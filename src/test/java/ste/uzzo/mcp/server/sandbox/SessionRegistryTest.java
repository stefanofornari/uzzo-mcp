package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** The server ends sessions itself, because Spring AI MCP does not tell it (sandbox/US-000023). */
class SessionRegistryTest {

    private final MutableClock clock = new MutableClock("2026-12-03T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final List<String> ended = new ArrayList<>();

    SessionRegistryTest() {
        sessions.onEnd(ended::add);
    }

    @Test
    void a_session_is_active_after_it_is_touched_and_unknown_before() {
        then(sessions.isActive("S1")).isFalse();

        sessions.touch("S1");

        then(sessions.isActive("S1")).isTrue();
        then(sessions.isActive("S2")).isFalse();
        then(sessions.isActive(null)).isFalse();
    }

    @Test
    void ending_a_session_tells_the_listeners_once() {
        sessions.touch("S1");

        sessions.end("S1");
        sessions.end("S1");
        sessions.end("never-seen");

        then(sessions.isActive("S1")).isFalse();
        then(ended).containsExactly("S1");
    }

    @Test
    void a_session_expires_when_it_is_idle_for_the_timeout() {
        sessions.touch("S1");

        clock.advance(Duration.ofMinutes(29));
        then(sessions.isActive("S1")).isTrue();

        clock.advance(Duration.ofMinutes(1));
        then(sessions.isActive("S1")).isFalse();
        then(ended).containsExactly("S1");
    }

    @Test
    void using_a_session_keeps_it_alive() {
        sessions.touch("S1");

        clock.advance(Duration.ofMinutes(20));
        sessions.touch("S1");
        clock.advance(Duration.ofMinutes(20));

        then(sessions.isActive("S1")).isTrue();
    }

    @Test
    void only_the_idle_sessions_expire() {
        sessions.touch("idle");
        clock.advance(Duration.ofMinutes(20));
        sessions.touch("busy");
        clock.advance(Duration.ofMinutes(15));

        sessions.sweep();

        then(sessions.isActive("busy")).isTrue();
        then(sessions.isActive("idle")).isFalse();
        then(ended).containsExactly("idle");
    }

    @Test
    void touching_a_session_with_no_id_does_nothing() {
        sessions.touch(null);

        then(ended).isEmpty();
    }

    @Test
    void temporary_directory_is_optional_and_removed_when_the_session_ends() throws Exception {
        then(sessions.temporaryDirectory(null)).isEmpty();
        then(sessions.temporaryDirectory("unknown")).isEmpty();

        sessions.touch("S1");
        Path temporary = sessions.temporaryDirectory("S1").orElseThrow();

        then(temporary).exists();
        then(sessions.temporaryDirectoryIfPresent("S1")).contains(temporary);

        sessions.end("S1");

        then(temporary).doesNotExist();
        then(sessions.temporaryDirectoryIfPresent("S1")).isEmpty();
        then(sessions.temporaryDirectory("S1")).isEmpty();
    }

    @Test
    void closing_the_registry_removes_all_session_temporary_directories() throws Exception {
        sessions.touch("S1");
        sessions.touch("S2");
        Path first = sessions.temporaryDirectory("S1").orElseThrow();
        Path second = sessions.temporaryDirectory("S2").orElseThrow();

        sessions.close();

        then(first).doesNotExist();
        then(second).doesNotExist();
        then(ended).containsExactly("S1", "S2");
    }

    @Test
    void the_idle_timeout_has_to_be_positive() {
        thenThrownBy(() -> new SessionRegistry(clock, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> new SessionRegistry(clock, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
