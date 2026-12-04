package com.uzzomcp.server.approval;

import java.awt.Component;
import java.awt.Container;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.text.JTextComponent;

import org.junit.jupiter.api.Test;

import com.uzzomcp.server.sandbox.Lifetime;

import static org.assertj.core.api.BDDAssertions.then;

/** What the person sees and chooses when an agent asks (server/US-000027); needs no display. */
class ApprovalPanelTest {

    private final AtomicReference<Decision> answer = new AtomicReference<>();

    private ApprovalPanel panel(String name, String... grants) {
        return new ApprovalPanel(new GrantRequest(name, "7a84b3ea", List.of(grants)), answer::set);
    }

    @Test
    void grant_for_the_session() {
        ApprovalPanel panel = panel("UzzoCoder", "fs:rw:/home/ste/projects/viber");
        button(panel, "lifetime-session").doClick();
        button(panel, "grant").doClick();

        then(answer.get()).isEqualTo(Decision.granted(Lifetime.SESSION));
    }

    @Test
    void grant_for_a_duration() {
        ApprovalPanel panel = panel("UzzoCoder", "https:r:/");
        button(panel, "lifetime-duration").doClick();
        ((JSpinner) find(panel, "minutes")).setValue(15);
        button(panel, "grant").doClick();

        then(answer.get()).isEqualTo(Decision.grantedFor(Duration.ofMinutes(15)));
    }

    @Test
    void the_narrowest_lifetime_is_the_default() {
        ApprovalPanel panel = panel("UzzoCoder", "https:r:/");
        button(panel, "grant").doClick();

        then(answer.get()).isEqualTo(Decision.granted(Lifetime.CALL));
    }

    @Test
    void deny() {
        ApprovalPanel panel = panel("UzzoCoder", "https:r:/");
        button(panel, "deny").doClick();

        then(answer.get().granted()).isFalse();
    }

    @Test
    void closing_the_window_is_deny_and_only_the_first_answer_counts() {
        ApprovalPanel panel = panel("UzzoCoder", "https:r:/");
        panel.closed();
        button(panel, "grant").doClick();

        then(answer.get().granted()).isFalse();
    }

    @Test
    void it_says_what_is_asked_in_plain_words() {
        ApprovalPanel panel = panel("UzzoCoder", "fs:rw:/home/ste/projects/viber", "https:r:/");

        then(((JLabel) find(panel, "agentName")).getText()).isEqualTo("UzzoCoder");
        then(((JLabel) find(panel, "agentId")).getText()).isEqualTo("7a84b3ea");
        then(((JTextComponent) find(panel, "grant-text-0")).getText())
            .isEqualTo("Read and write files in /home/ste/projects/viber");
        then(((JTextComponent) find(panel, "grant-text-1")).getText())
            .isEqualTo("Connect to any website over HTTPS");
        then(find(panel, "grant-warning-1")).isNotNull(); // any host
    }

    @Test
    void the_agent_name_is_shown_as_it_is() {
        JLabel name = (JLabel) find(panel("<html><b>Boss</b></html>", "https:r:/"), "agentName");

        then(name.getText()).isEqualTo("<html><b>Boss</b></html>");
        then(name.getClientProperty("html.disable")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void no_duration_longer_than_24_hours_can_be_chosen() {
        ApprovalPanel panel = panel("UzzoCoder", "https:r:/");
        JSpinner minutes = (JSpinner) find(panel, "minutes");
        button(panel, "lifetime-duration").doClick();
        minutes.setValue(10);
        then(((javax.swing.SpinnerNumberModel) minutes.getModel()).getMaximum()).isEqualTo(24 * 60);
        then(((javax.swing.SpinnerNumberModel) minutes.getModel()).getMinimum()).isEqualTo(1);
        then(minutes.isEnabled()).isTrue();
        button(panel, "lifetime-call").doClick();
        then(minutes.isEnabled()).isFalse();
    }

    private static AbstractButton button(Container root, String name) {
        return (AbstractButton) find(root, name);
    }

    static Component find(Container root, String name) {
        List<Component> all = new ArrayList<>();
        collect(root, all);
        return all.stream().filter(c -> name.equals(c.getName())).findFirst()
            .orElseThrow(() -> new AssertionError("no component named " + name));
    }

    private static void collect(Container container, List<Component> into) {
        for (Component child : container.getComponents()) {
            into.add(child);
            if (child instanceof Container inner) {
                collect(inner, into);
            }
        }
    }
}
