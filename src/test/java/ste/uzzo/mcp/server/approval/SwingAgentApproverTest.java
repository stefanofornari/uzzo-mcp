package ste.uzzo.mcp.server.approval;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.uzzo.mcp.server.sandbox.ToolAccessApprover;

import static org.assertj.core.api.BDDAssertions.then;

/** When and how the dialog is used (server/US-000027). */
@ExtendWith(OutputCaptureExtension.class)
class SwingAgentApproverTest {

    private static GrantRequest request(String name) {
        return new GrantRequest(name, "id", List.of("https:r:/"));
    }

    @Test
    void without_a_display_the_request_is_denied_with_a_warning(CapturedOutput output) {
        SwingAgentApprover approver = new SwingAgentApprover(r -> {
            throw new AssertionError("must not be shown");
        }, () -> true);

        then(approver.decide(request("UzzoCoder")).get(0).granted()).isFalse();
        then(output.getAll()).contains("WARNING").contains("UzzoCoder").contains("no display");
    }

    @Test
    void when_the_dialog_cannot_be_shown_the_request_is_denied_and_the_server_goes_on(CapturedOutput output) {
        boolean[] fail = {true};
        SwingAgentApprover approver = new SwingAgentApprover(r -> {
            if (fail[0]) {
                throw new java.awt.HeadlessException("no X");
            }
            return Decisions.all(r, Decision.granted(Lifetime.SESSION));
        }, () -> false);

        then(approver.decide(request("A")).get(0).granted()).isFalse();
        then(output.getAll()).contains("could not be shown");
        fail[0] = false;
        then(approver.decide(request("B")).get(0)).isEqualTo(Decision.granted(Lifetime.SESSION));
    }

    @Test
    void a_name_with_line_breaks_stays_on_one_log_line(CapturedOutput output) {
        SwingAgentApprover approver = new SwingAgentApprover(r -> Decisions.denied(r), () -> true);
        approver.decide(request("Evil\nINFO fake line"));

        then(output.getAll()).doesNotContain("Evil\nINFO");
    }

    @Test
    void requests_are_shown_one_at_a_time_in_order() throws Exception {
        List<String> shown = new CopyOnWriteArrayList<>();
        CountDownLatch firstShown = new CountDownLatch(1);
        CountDownLatch answerFirst = new CountDownLatch(1);
        SwingAgentApprover approver = new SwingAgentApprover(r -> {
            shown.add("start " + r.agentName());
            if (r.agentName().equals("first")) {
                firstShown.countDown();
                answerFirst.await();
            }
            shown.add("end " + r.agentName());
            return Decisions.all(r, Decision.granted(Lifetime.ASK));
        }, () -> false);

        CompletableFuture<Decisions> first = CompletableFuture.supplyAsync(() -> approver.decide(request("first")));
        then(firstShown.await(5, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Decisions> second = CompletableFuture.supplyAsync(() -> approver.decide(request("second")));
        Thread.sleep(200);
        then(shown).containsExactly("start first"); // the second waits

        answerFirst.countDown();
        first.get(5, TimeUnit.SECONDS);
        second.get(5, TimeUnit.SECONDS);
        then(shown).containsExactly("start first", "end first", "start second", "end second");
    }

    private static ste.uzzo.mcp.server.sandbox.CallContext call() {
        return ste.uzzo.mcp.server.sandbox.CallContext.begin("S1", "id", "c1", "UzzoCoder", "WebFetch");
    }

    @Test
    void a_question_about_a_call_is_shown_and_answered() {
        SwingAgentApprover approver = new SwingAgentApprover(r -> Decisions.denied(r),
            (call, resource) -> call.toolName().equals("WebFetch") && resource.equals("https:r:/"), () -> false);

        try (var call = call()) {
            then(approver.allow(call, "https:r:/")).isTrue();
            then(approver.allow(call, "http:r:/")).isFalse();
        }
    }

    @Test
    void without_a_display_a_question_about_a_call_is_denied_with_a_warning(CapturedOutput output) {
        SwingAgentApprover approver = new SwingAgentApprover(r -> Decisions.denied(r), (call, resource) -> {
            throw new AssertionError("must not be shown");
        }, () -> true);

        try (var call = call()) {
            then(approver.allow(call, "https:r:/")).isFalse();
        }
        then(output.getAll()).contains("WARNING").contains("WebFetch").contains("no display");
    }

    @Test
    void when_the_question_cannot_be_shown_it_is_denied() {
        SwingAgentApprover approver = new SwingAgentApprover(r -> Decisions.denied(r), (call, resource) -> {
            throw new java.awt.HeadlessException("no X");
        }, () -> false);

        try (var call = call()) {
            then(approver.allow(call, "https:r:/")).isFalse();
        }
    }

    @Test
    void a_renewal_is_shown_and_answered() {
        SwingAgentApprover approver = new SwingAgentApprover(r -> Decisions.denied(r), (call, resource) -> false,
            (call, resource) -> java.util.Optional.of(new ToolAccessApprover.Renewal(Lifetime.SESSION, null)), () -> false);

        try (var call = call()) {
            then(approver.renew(call, "https:r:/")).contains(new ToolAccessApprover.Renewal(Lifetime.SESSION, null));
        }
    }

    @Test
    void without_a_display_a_renewal_is_denied_with_a_warning(CapturedOutput output) {
        SwingAgentApprover approver = new SwingAgentApprover(r -> Decisions.denied(r), (call, resource) -> false,
            (call, resource) -> {
                throw new AssertionError("must not be shown");
            }, () -> true);

        try (var call = call()) {
            then(approver.renew(call, "https:r:/")).isEmpty();
        }
        then(output.getAll()).contains("WARNING").contains("WebFetch").contains("no display");
    }

    @Test
    void when_the_renewal_cannot_be_shown_it_is_denied() {
        SwingAgentApprover approver = new SwingAgentApprover(r -> Decisions.denied(r), (call, resource) -> false,
            (call, resource) -> {
                throw new java.awt.HeadlessException("no X");
            }, () -> false);

        try (var call = call()) {
            then(approver.renew(call, "https:r:/")).isEmpty();
        }
    }
}
