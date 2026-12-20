package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool call that uses a timed grant whose time is over makes the server ask the person whether to
 * renew it (sandbox/US-000046). The questions go to a fake approver.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class ExpiredGrantTest {

    @TempDir
    Path tools;

    @TempDir
    Path work;

    private final MutableClock clock = new MutableClock("2026-12-20T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(clock, sessions);
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final AtomicReference<Optional<ToolAccessApprover.Renewal>> answer = new AtomicReference<>(Optional.empty());
    private Path project;
    private String resource;

    @BeforeEach
    void install() throws Exception {
        work = work.toRealPath();
        project = Files.createDirectories(work.resolve("viber"));
        Files.writeString(project.resolve("Main.java"), "class Main {}");
        resource = "fs:r:" + project;
        ActiveGrants.use(grants);
        ActiveGrants.useApprover(new ToolAccessApprover() {
            @Override
            public boolean allow(CallContext call, String grant) {
                asked.add("allow|" + grant);
                return true;
            }

            @Override
            public Optional<Renewal> renew(CallContext call, String grant) {
                asked.add("renew|" + call.toolName() + "|" + grant);
                return answer.get();
            }
        });
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    @Test
    void the_person_is_asked_to_renew_a_grant_whose_time_is_over() throws Exception {
        expire();
        answer.set(Optional.of(new ToolAccessApprover.Renewal(Lifetime.SESSION, null)));

        then(read()).isEqualTo("class Main {}");
        then(asked).containsExactly("renew|Read|" + resource);
    }

    @Test
    void a_renewal_for_the_session_is_not_asked_again() throws Exception {
        expire();
        answer.set(Optional.of(new ToolAccessApprover.Renewal(Lifetime.SESSION, null)));

        read();
        read();

        then(asked.size()).isEqualTo(1);
    }

    @Test
    void a_renewal_for_a_time_lasts_that_time() throws Exception {
        expire();
        answer.set(Optional.of(new ToolAccessApprover.Renewal(Lifetime.DURATION, Duration.ofMinutes(30))));

        read();
        clock.advance(Duration.ofMinutes(29));
        sessions.touch("S1");
        read();
        then(asked.size()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(2));
        sessions.touch("S1");
        read();
        then(asked.size()).isEqualTo(2);
    }

    @Test
    void a_renewal_as_ask_every_time_asks_at_the_next_call() throws Exception {
        expire();
        answer.set(Optional.of(new ToolAccessApprover.Renewal(Lifetime.ASK, null)));

        read();
        read();

        then(asked).containsExactly("renew|Read|" + resource, "allow|" + resource);
    }

    @Test
    void a_renewal_as_ask_every_time_allows_the_rest_of_the_call_without_asking() throws Exception {
        expire();
        answer.set(Optional.of(new ToolAccessApprover.Renewal(Lifetime.ASK, null)));

        String result = run("Three", "String a = " + expression() + "; return a + " + expression() + ";");

        then(result).isEqualTo("class Main {}class Main {}");
        then(asked).containsExactly("renew|Three|" + resource);
    }

    @Test
    void a_refusal_denies_the_call_and_the_next_call_asks_again() throws Exception {
        expire();

        thenThrownBy(this::read).hasMessageContaining("denied");
        thenThrownBy(this::read).hasMessageContaining("denied");

        then(asked.size()).isEqualTo(2);
    }

    @Test
    void a_refusal_lasts_for_the_call() throws Exception {
        expire();

        String result = run("Twice", "int denied = 0; for (int i = 0; i < 2; i++) { try { " + expression()
            + "; } catch (SecurityException e) { denied++; } } return String.valueOf(denied);");

        then(result).isEqualTo("2");
        then(asked.size()).isEqualTo(1);
    }

    @Test
    void a_grant_that_was_never_given_is_denied_and_not_asked() throws Exception {
        sessions.touch("S1");

        thenThrownBy(this::read).hasMessageContaining("denied");
        then(asked).isEmpty();
    }

    @Test
    void an_expired_grant_does_not_cover_what_it_never_covered() throws Exception {
        expire();
        answer.set(Optional.of(new ToolAccessApprover.Renewal(Lifetime.SESSION, null)));

        thenThrownBy(() -> run("Etc", "return new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\"/etc/hostname\")));"))
            .hasMessageContaining("denied");
        then(asked).isEmpty();
    }

    @Test
    void an_idle_session_loses_its_grants_and_nobody_is_asked() throws Exception {
        grants.add("S1", resource, Lifetime.DURATION, Duration.ofMinutes(10));
        clock.advance(Duration.ofMinutes(31)); // longer than the idle timeout
        answer.set(Optional.of(new ToolAccessApprover.Renewal(Lifetime.SESSION, null)));

        thenThrownBy(this::read).hasMessageContaining("denied");
        then(asked).isEmpty();
    }

    @Test
    void without_a_way_to_ask_nothing_is_renewed() throws Exception {
        ActiveGrants.useApprover(null);
        expire();

        thenThrownBy(this::read).hasMessageContaining("denied");
    }

    @Test
    void an_approver_that_fails_denies() throws Exception {
        ActiveGrants.useApprover(new ToolAccessApprover() {
            @Override
            public boolean allow(CallContext call, String grant) {
                return false;
            }

            @Override
            public Optional<Renewal> renew(CallContext call, String grant) {
                throw new IllegalStateException("boom");
            }
        });
        expire();

        thenThrownBy(this::read).hasMessageContaining("denied");
    }

    /** A timed grant of the session whose time is over while the session is still in use. */
    private void expire() {
        grants.add("S1", resource, Lifetime.DURATION, Duration.ofMinutes(10));
        clock.advance(Duration.ofMinutes(11));
        sessions.touch("S1");
    }

    private String read() throws Exception {
        return run("Read", "return " + expression() + ";");
    }

    private String expression() {
        return "new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(\""
            + project.resolve("Main.java").toString().replace("\\", "\\\\") + "\")))";
    }

    private String run(String name, String body) throws Exception {
        Path jars = Files.createTempDirectory(tools, name);
        ToolCallback tool = SandboxTools.tool(jars, name, body);
        return tool.call("{}", SandboxTools.session("S1"));
    }
}
