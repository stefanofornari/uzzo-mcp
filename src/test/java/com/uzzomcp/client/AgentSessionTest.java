package com.uzzomcp.client;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.uzzomcp.server.approval.AgentApprover;
import com.uzzomcp.server.approval.Decision;
import com.uzzomcp.server.approval.Decisions;
import com.uzzomcp.server.sandbox.CallContext;
import com.uzzomcp.server.sandbox.GrantStore;
import com.uzzomcp.server.sandbox.Lifetime;
import com.uzzomcp.server.sandbox.SessionRegistry;
import dev.langchain4j.service.AiServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenCode;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Registering the agent and ending the session from the client library
 * (discovery/US-000031 and discovery/US-000032), against a real server.
 */
class AgentSessionTest {

    private static final String AGENT = "7a84b3ea-eddb-11f1-ae82-976b6c1f3868";

    interface Assistant {
        String chat(String message);
    }

    @TempDir
    Path tools;

    private final AtomicReference<Decision> answer = new AtomicReference<>(Decision.granted(Lifetime.SESSION));
    private final AgentApprover approver = request -> Decisions.all(request, answer.get());

    @Test
    void agent_is_registered_in_the_session_of_the_provider() throws Exception {
        try (RunningServer server = RunningServer.start(tools, approver, "Echo");
             ServerToolProvider provider = ServerToolProvider.of(server.url())) {

            RegistrationResult result = provider.registerAgent("UzzoCoder", AGENT, Path.of("/home/ste/projects/viber"),
                List.of("fs:ro:/home/ste/projects/viber"));

            then(result.agentId()).isEqualTo(AGENT);
            then(result.grants()).singleElement().satisfies(grant -> {
                then(grant.grant()).isEqualTo("fs:ro:/home/ste/projects/viber");
                then(grant.accepted()).isTrue();
                then(grant.lifetime()).isEqualTo("SESSION");
            });
            GrantStore grants = server.bean(GrantStore.class);
            try (CallContext call = CallContext.begin(provider.sessionId(), null, "c1")) {
                then(grants.find(call, "fs:ro:/home/ste/projects/viber")).isPresent();
            }
        }
    }

    @Test
    void a_denial_is_a_result() throws Exception {
        answer.set(Decision.denied());
        try (RunningServer server = RunningServer.start(tools, approver, "Echo");
             ServerToolProvider provider = ServerToolProvider.of(server.url())) {

            RegistrationResult result = provider.registerAgent("UzzoCoder", AGENT, Path.of("/home/ste"),
                List.of("fs:ro:/home/ste", "https:r:/"));

            then(result.grants()).extracting(RegistrationResult.GrantOutcome::accepted).containsExactly(false, false);
            then(result.grants()).extracting(RegistrationResult.GrantOutcome::lifetime).containsOnlyNulls();
        }
    }

    @Test
    void a_refusal_of_the_server_carries_its_message() throws Exception {
        try (RunningServer server = RunningServer.start(tools, approver, "Echo");
             ServerToolProvider provider = ServerToolProvider.of(server.url())) {

            thenThrownBy(() -> provider.registerAgent("UzzoCoder", AGENT, Path.of("/home/ste"), List.of("rm -rf /")))
                .isInstanceOf(ServerRequestException.class)
                .hasMessageContaining("rm -rf /");
            thenThrownBy(() -> provider.registerAgent("UzzoCoder", "not-a-uuid", Path.of("/home/ste"), List.of()))
                .isInstanceOf(ServerRequestException.class)
                .hasMessageContaining("UUID");
        }
    }

    @Test
    void registering_with_the_server_gone_says_that_it_is_unavailable() throws Exception {
        ServerToolProvider provider;
        try (RunningServer server = RunningServer.start(tools, approver, "Echo")) {
            provider = ServerToolProvider.of(server.url());
        }
        try (provider) {
            thenThrownBy(() -> provider.registerAgent("UzzoCoder", AGENT, Path.of("/home/ste"), List.of()))
                .isInstanceOf(ServerUnavailableException.class)
                .hasMessageContaining("cannot be reached");
        }
    }

    @Test
    void ending_the_session_drops_it_and_its_grants() throws Exception {
        try (RunningServer server = RunningServer.start(tools, approver, "Echo");
             ServerToolProvider provider = ServerToolProvider.of(server.url())) {
            provider.registerAgent("UzzoCoder", AGENT, Path.of("/home/ste"), List.of("fs:ro:/home/ste"));
            String session = provider.sessionId();
            SessionRegistry sessions = server.bean(SessionRegistry.class);
            then(sessions.isActive(session)).isTrue();

            provider.endSession();

            then(sessions.isActive(session)).isFalse();
            try (CallContext call = CallContext.begin(session, null, "c1")) {
                then(server.bean(GrantStore.class).find(call, "fs:ro:/home/ste")).isEmpty();
            }
        }
    }

    @Test
    void the_provider_is_not_usable_after_the_session_has_ended() throws Exception {
        try (RunningServer server = RunningServer.start(tools, approver, "Echo");
             ServerToolProvider provider = ServerToolProvider.of(server.url())) {
            provider.endSession();

            Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(new ServerToolProviderTest.CallingModel("Echo"))
                .toolProvider(provider)
                .build();
            thenThrownBy(() -> assistant.chat("say hello"))
                .hasRootCauseInstanceOf(SessionEndedException.class)
                .hasStackTraceContaining("has ended");
            thenThrownBy(() -> provider.registerAgent("UzzoCoder", AGENT, Path.of("/home/ste"), List.of()))
                .isInstanceOf(SessionEndedException.class);
        }
    }

    @Test
    void ending_twice_is_not_an_error() throws Exception {
        try (RunningServer server = RunningServer.start(tools, approver, "Echo");
             ServerToolProvider provider = ServerToolProvider.of(server.url())) {
            provider.endSession();

            thenCode(provider::endSession).doesNotThrowAnyException();
        }
    }

    @Test
    void ending_with_the_server_gone_says_that_it_is_unavailable() throws Exception {
        ServerToolProvider provider;
        try (RunningServer server = RunningServer.start(tools, approver, "Echo")) {
            provider = ServerToolProvider.of(server.url());
        }
        try (provider) {
            thenThrownBy(provider::endSession)
                .isInstanceOf(ServerUnavailableException.class);
        }
    }

    @Test
    void closing_the_provider_ends_the_session() throws Exception {
        try (RunningServer server = RunningServer.start(tools, approver, "Echo")) {
            ServerToolProvider provider = ServerToolProvider.of(server.url());
            String session = provider.sessionId();
            SessionRegistry sessions = server.bean(SessionRegistry.class);
            then(sessions.isActive(session)).isTrue();

            provider.close();

            then(sessions.isActive(session)).isFalse();
        }
    }
}
