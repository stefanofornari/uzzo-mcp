package ste.uzzo.mcp.server.tools;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import ste.uzzo.mcp.server.approval.Decision;
import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.approval.GrantRequest;
import ste.uzzo.mcp.server.sandbox.CallContext;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** Registering an agent and asking for its grants (tools/US-000026). */
@ExtendWith(OutputCaptureExtension.class)
class AgentRegistrationTest {

    private static final String ID = "7a84b3ea-eddb-11f1-ae82-976b6c1f3868";
    private static final String BASE = "/home/ste/projects/viber";
    private static final List<String> GRANTS = List.of("fs:rw:" + BASE, "https:r:/");

    private final java.time.Clock clock = java.time.Clock.fixed(java.time.Instant.parse("2026-12-05T10:00:00Z"), java.time.ZoneOffset.UTC);
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore store = new GrantStore(clock, sessions);
    private final List<GrantRequest> asked = new ArrayList<>();
    private Decision answer = Decision.granted(Lifetime.SESSION);
    private java.util.function.Function<GrantRequest, Decisions> answers = request -> Decisions.all(request, answer);
    private final AgentRegistration registration = new AgentRegistration(request -> {
        asked.add(request);
        return answers.apply(request);
    }, store, sessions);

    private AgentRegistration.Result register(String session, List<String> grants) {
        sessions.touch(session);
        return registration.register(session, "UzzoCoder", ID, BASE, grants);
    }

    private boolean has(String session, String resource) {
        try (CallContext call = CallContext.begin(session, null, "c")) {
            return store.find(call, resource).isPresent();
        }
    }

    @Test
    void register_and_get_the_grants() {
        AgentRegistration.Result result = register("S1", GRANTS);

        then(result.grants().stream().map(AgentRegistration.GrantResult::accepted).toList()).containsExactly(true, true);
        then(result.grants().get(0).lifetime()).isEqualTo("SESSION");
        then(has("S1", "https:r:/")).isTrue();
        then(registration.agent("S1").orElseThrow().name()).isEqualTo("UzzoCoder");
        then(asked.get(0).grants()).isEqualTo(GRANTS);
    }

    @Test
    void the_grants_and_their_decisions_are_logged(CapturedOutput output) {
        answers = request -> new Decisions(List.of(Decision.granted(Lifetime.SESSION), Decision.denied()));

        register("S1", GRANTS);

        then(output.getAll())
            .contains("registered in session S1 with base directory " + Path.of(BASE))
            .contains("grant fs:rw:" + BASE + " accepted, lifetime SESSION")
            .contains("grant https:r:/ refused");
    }

    @Test
    void a_duration_is_reported() {
        answer = Decision.grantedFor(Duration.ofMinutes(15));
        AgentRegistration.Result result = register("S1", GRANTS);

        then(result.grants().get(0).lifetime()).isEqualTo("DURATION");
        then(result.grants().get(0).expiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(15)));
    }

    @Test
    void each_grant_has_its_own_decision_and_lifetime() {
        answers = request -> new Decisions(List.of(Decision.granted(Lifetime.SESSION), Decision.granted(Lifetime.ASK)));
        AgentRegistration.Result result = register("S1", GRANTS);

        then(result.grants().get(0).lifetime()).isEqualTo("SESSION");
        then(result.grants().get(1).lifetime()).isEqualTo("ASK");
        then(has("S1", "fs:rw:" + BASE)).isTrue();
        then(has("S1", "https:r:/")).isFalse(); // ASK: kept, but it allows nothing by itself
    }

    @Test
    void one_grant_can_be_refused_and_the_other_accepted() {
        answers = request -> new Decisions(List.of(Decision.denied(), Decision.granted(Lifetime.SESSION)));
        AgentRegistration.Result result = register("S1", GRANTS);

        then(result.grants().stream().map(AgentRegistration.GrantResult::accepted).toList()).containsExactly(false, true);
        then(has("S1", "fs:rw:" + BASE)).isFalse();
        then(has("S1", "https:r:/")).isTrue();
    }

    @Test
    void a_grant_the_answer_does_not_cover_is_denied() {
        answers = request -> new Decisions(List.of(Decision.granted(Lifetime.SESSION)));
        AgentRegistration.Result result = register("S1", GRANTS);

        then(result.grants().stream().map(AgentRegistration.GrantResult::accepted).toList()).containsExactly(true, false);
    }

    @Test
    void denied_is_a_result_and_gives_no_grants() {
        answer = Decision.denied();
        AgentRegistration.Result result = register("S1", GRANTS);

        then(result.grants().stream().map(AgentRegistration.GrantResult::accepted).toList()).containsExactly(false, false);
        then(has("S1", "https:r:/")).isFalse();
    }

    @Test
    void an_invalid_request_is_an_error_and_the_person_is_not_asked() {
        for (String grant : List.of("fs:rw", "ftp:r:/", "fs:x:/home/ste", "fs:rw:relative/dir", "https:r:/some/path")) {
            thenThrownBy(() -> register("S1", List.of(grant)))
                .isInstanceOf(IllegalArgumentException.class);
        }
        thenThrownBy(() -> register("S1", List.of("fs:rw"))).hasMessageContaining("fs:rw");
        then(asked.isEmpty()).isTrue();
    }

    @Test
    void userinfo_is_a_valid_grant() {
        AgentRegistration.Result result = register("S1", List.of("userinfo:r:/"));

        then(result.grants().get(0).accepted()).isTrue();
        then(result.grants().get(0).lifetime()).isEqualTo("SESSION");
        then(has("S1", "userinfo:r:/")).isTrue();
        then(asked.get(0).grants()).containsExactly("userinfo:r:/");
    }

    @Test
    void an_invalid_userinfo_grant_is_refused_naming_the_grant_and_the_person_is_not_asked() {
        for (String grant : List.of("userinfo:rw:/", "userinfo:ro:/", "userinfo:r:/home", "userinfo:r:/extra",
                "userinfo:r", "userinfo:", "UserInfo:r:/")) {
            thenThrownBy(() -> register("S1", List.of(grant)))
                .as(grant)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(grant);
        }
        then(asked).isEmpty();
    }

    @Test
    void the_error_for_an_unknown_resource_lists_the_supported_ones() {
        thenThrownBy(() -> register("S1", List.of("ftp:r:/")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("use fs, http, https, userinfo or process");
    }

    @Test
    void process_e_mvn_is_a_valid_grant_for_the_session() {
        AgentRegistration.Result result = register("S1", List.of("process:e:mvn"));

        then(result.grants().get(0).accepted()).isTrue();
        then(result.grants().get(0).lifetime()).isEqualTo("SESSION");
        then(has("S1", "process:e:mvn")).isTrue();
        then(asked.get(0).grants()).containsExactly("process:e:mvn");
    }

    @Test
    void process_e_mvn_keeps_the_lifetime_the_person_chose() {
        for (Decision decision : List.of(Decision.granted(Lifetime.ASK), Decision.grantedFor(Duration.ofMinutes(5)))) {
            answer = decision;
            AgentRegistration.Result result = register("S1", List.of("process:e:mvn"));

            then(result.grants().get(0).accepted()).as(decision.toString()).isTrue();
            then(result.grants().get(0).lifetime()).as(decision.toString()).isEqualTo(decision.lifetime().name());
        }
    }

    @Test
    void an_invalid_process_grant_is_refused_naming_the_grant_and_the_person_is_not_asked() {
        for (String grant : List.of("process:r:mvn", "process:rw:mvn", "process:e:bash", "process:e:/",
                "process:e:mvn ", "process:e", "Process:e:mvn")) {
            thenThrownBy(() -> register("S1", List.of(grant)))
                .as(grant)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(grant);
        }
        then(asked).isEmpty();
    }

    @Test
    void an_invalid_agent_is_an_error_and_the_person_is_not_asked() {
        thenThrownBy(() -> registration.register("S1", " ", ID, BASE, GRANTS)).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> registration.register("S1", "A", "nope", BASE, GRANTS)).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> registration.register("S1", "A", ID, "relative", GRANTS)).isInstanceOf(IllegalArgumentException.class);
        thenThrownBy(() -> registration.register(null, "A", ID, BASE, GRANTS)).isInstanceOf(IllegalArgumentException.class);
        then(asked.isEmpty()).isTrue();
    }

    @Test
    void registering_again_replaces_the_previous_registration() {
        register("S1", GRANTS);
        answer = Decision.granted(Lifetime.SESSION);
        register("S1", List.of("http:r:/"));

        then(asked.size()).isEqualTo(2);
        then(has("S1", "https:r:/")).isFalse();
        then(has("S1", "fs:rw:" + BASE)).isFalse();
        then(has("S1", "http:r:/")).isTrue();
    }

    @Test
    void grants_belong_to_their_session_and_end_with_it() {
        register("S1", GRANTS);

        then(has("S2", "https:r:/")).isFalse();
        sessions.end("S1");
        then(has("S1", "https:r:/")).isFalse();
        then(registration.agent("S1")).isEmpty();
    }

    @Test
    void without_a_registration_there_are_no_grants() {
        sessions.touch("S1");

        then(has("S1", "https:r:/")).isFalse();
        then(registration.agent("S1")).isEmpty();
    }
}
