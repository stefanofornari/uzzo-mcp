package ste.uzzo.mcp.server.tools;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ste.uzzo.mcp.server.approval.Decision;
import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.approval.GrantRequest;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;

import static org.assertj.core.api.BDDAssertions.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Registering an agent over HTTP (transport/US-000030). */
class RegistrationControllerTest {

    private static final String BODY = "{\"name\":\"UzzoCoder\",\"id\":\"7a84b3ea-eddb-11f1-ae82-976b6c1f3868\","
        + "\"basedir\":\"/home/ste/projects/viber\",\"grants\":%s}";

    private final SessionRegistry sessions = new SessionRegistry(Clock.systemUTC(), Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(Clock.systemUTC(), sessions);
    private final List<GrantRequest> asked = new ArrayList<>();
    private Decision answer = Decision.granted(Lifetime.SESSION);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new RegistrationController(
        new AgentRegistration(request -> {
            asked.add(request);
            return Decisions.all(request, answer);
        }, grants, sessions), sessions)).build();

    private org.springframework.test.web.servlet.ResultActions register(String session, String body) throws Exception {
        var request = post("/uzzo/register").contentType(MediaType.APPLICATION_JSON).content(body);
        if (session != null) {
            request.header("Mcp-Session-Id", session);
        }
        return mvc.perform(request);
    }

    @Test
    void register_over_http() throws Exception {
        sessions.touch("S1");

        register("S1", BODY.formatted("[\"fs:rw:/home/ste/projects/viber\",\"https:r:/\",\"userinfo:r:/\"]"))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.allOf(
                org.hamcrest.Matchers.containsString("\"accepted\":true"),
                org.hamcrest.Matchers.containsString("SESSION"),
                org.hamcrest.Matchers.containsString("userinfo:r:/"))));
        then(asked.size()).isEqualTo(1);
    }

    @Test
    void an_invalid_userinfo_grant_is_400_naming_it_and_the_person_is_not_asked() throws Exception {
        sessions.touch("S1");

        register("S1", BODY.formatted("[\"userinfo:r:/some/path\"]")).andExpect(status().isBadRequest())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("userinfo:r:/some/path")));
        then(asked).isEmpty();
    }

    @Test
    void a_denial_is_a_normal_answer() throws Exception {
        answer = Decision.denied();
        sessions.touch("S1");

        register("S1", BODY.formatted("[\"https:r:/\"]"))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("\"accepted\":false")));
    }

    @Test
    void no_session_is_400_and_the_person_is_not_asked() throws Exception {
        register(null, BODY.formatted("[\"https:r:/\"]")).andExpect(status().isBadRequest());
        then(asked.isEmpty()).isTrue();
    }

    @Test
    void an_unknown_session_is_404_and_the_person_is_not_asked() throws Exception {
        register("nope", BODY.formatted("[\"https:r:/\"]")).andExpect(status().isNotFound());
        sessions.touch("S1");
        sessions.end("S1");
        register("S1", BODY.formatted("[\"https:r:/\"]")).andExpect(status().isNotFound());
        then(asked.isEmpty()).isTrue();
    }

    @Test
    void a_malformed_request_is_400_naming_the_problem() throws Exception {
        sessions.touch("S1");

        register("S1", "not json").andExpect(status().isBadRequest());
        register("S1", BODY.formatted("[\"fs:rw\"]")).andExpect(status().isBadRequest())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("fs:rw")));
        register("S1", "{\"id\":\"x\",\"grants\":[]}").andExpect(status().isBadRequest());
        register("S1", BODY.formatted("\"https:r:/\"")).andExpect(status().isBadRequest());
        then(asked.isEmpty()).isTrue();
    }

    @Test
    void registering_again_asks_again() throws Exception {
        sessions.touch("S1");

        register("S1", BODY.formatted("[\"https:r:/\"]")).andExpect(status().isOk());
        register("S1", BODY.formatted("[\"http:r:/\"]")).andExpect(status().isOk());

        then(asked.size()).isEqualTo(2);
    }
}
