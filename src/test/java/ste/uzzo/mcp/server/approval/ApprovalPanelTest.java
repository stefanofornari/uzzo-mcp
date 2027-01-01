package ste.uzzo.mcp.server.approval;

import java.awt.Component;
import java.awt.Container;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;

import org.junit.jupiter.api.Test;

import ste.uzzo.mcp.server.sandbox.Lifetime;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * The panel of a request without a window: the default choice for all the grants and the
 * specific choice of one (server/US-000047). The panel builds the decisions, so it is tested here
 * by pressing its buttons; ApprovalDemo shows how it looks.
 */
class ApprovalPanelTest {

    private static final List<String> ITEMS = List.of("Don't Allow", "Ask me every time", "This session",
        "For 5 minutes", "For 30 minutes", "For 1 hour", "For 8 hours", "For 24 hours");

    private final AtomicReference<Decisions> answer = new AtomicReference<>();

    private ApprovalPanel panel(int grants) {
        List<String> resources = new ArrayList<>();
        for (int i = 0; i < grants; i++) {
            resources.add("fs:r:/tmp/" + i);
        }
        return new ApprovalPanel(new GrantRequest("UzzoCoder", "id", resources), answer::set);
    }

    private static <T extends Component> T find(Container root, String name, Class<T> type) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component) && name.equals(component.getName())) {
                return type.cast(component);
            }
            if (component instanceof Container container) {
                T found = find(container, name, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<ApprovalPanel.Choice> combo(ApprovalPanel panel, String name) {
        return find(panel, name, JComboBox.class);
    }

    private static JCheckBox defaultBox(ApprovalPanel panel, int grant) {
        return find(panel, "default-" + grant, JCheckBox.class);
    }

    private static void press(ApprovalPanel panel, String button) {
        find(panel, button, JButton.class).doClick();
    }

    private static List<String> labels(JComboBox<ApprovalPanel.Choice> combo) {
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < combo.getItemCount(); i++) {
            labels.add(combo.getItemAt(i).toString());
        }
        return labels;
    }

    @Test
    void the_dialog_opens_with_the_default_for_everything() {
        ApprovalPanel panel = panel(2);

        then(labels(combo(panel, "default-choice"))).containsExactlyElementsOf(ITEMS);
        then(combo(panel, "default-choice").getSelectedItem()).isEqualTo(ApprovalPanel.Choice.ASK);
        then(defaultBox(panel, 0).isSelected()).isTrue();
        then(defaultBox(panel, 1).isSelected()).isTrue();
    }

    @Test
    void granting_without_changing_anything_accepts_every_grant_as_ask() {
        ApprovalPanel panel = panel(2);

        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.granted(Lifetime.ASK), Decision.granted(Lifetime.ASK));
    }

    @Test
    void one_choice_for_all_the_grants() {
        ApprovalPanel panel = panel(3);

        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.SESSION);
        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.granted(Lifetime.SESSION),
            Decision.granted(Lifetime.SESSION), Decision.granted(Lifetime.SESSION));
    }

    @Test
    void a_grant_that_follows_the_default_cannot_change_its_own_choice() {
        ApprovalPanel panel = panel(2);

        then(combo(panel, "choice-0").isEnabled()).isFalse();
        then(combo(panel, "choice-1").isEnabled()).isFalse();
    }

    @Test
    void unchecking_offers_its_own_choice_with_the_current_default() {
        ApprovalPanel panel = panel(2);
        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.HOUR_1);

        defaultBox(panel, 1).doClick();

        then(combo(panel, "choice-1").isEnabled()).isTrue();
        then(combo(panel, "choice-1").getSelectedItem()).isEqualTo(ApprovalPanel.Choice.HOUR_1);
        then(combo(panel, "choice-0").isEnabled()).isFalse();
    }

    @Test
    void the_default_for_some_grants_and_a_specific_choice_for_others() {
        ApprovalPanel panel = panel(2);
        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.HOUR_1);

        defaultBox(panel, 1).doClick();
        combo(panel, "choice-1").setSelectedItem(ApprovalPanel.Choice.DONT);
        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.grantedFor(Duration.ofHours(1)), Decision.denied());
    }

    @Test
    void a_specific_choice_survives_a_change_of_the_default() {
        ApprovalPanel panel = panel(2);
        defaultBox(panel, 0).doClick();
        combo(panel, "choice-0").setSelectedItem(ApprovalPanel.Choice.SESSION);

        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.HOURS_8);
        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.granted(Lifetime.SESSION),
            Decision.grantedFor(Duration.ofHours(8)));
    }

    @Test
    void checking_default_again_follows_the_default() {
        ApprovalPanel panel = panel(2);
        defaultBox(panel, 0).doClick();
        combo(panel, "choice-0").setSelectedItem(ApprovalPanel.Choice.SESSION);

        defaultBox(panel, 0).doClick();
        press(panel, "grant");

        then(combo(panel, "choice-0").isEnabled()).isFalse();
        then(answer.get().grants()).containsExactly(Decision.granted(Lifetime.ASK), Decision.granted(Lifetime.ASK));
    }

    @Test
    void dont_allow_as_the_default_denies_every_grant_that_follows_it() {
        ApprovalPanel panel = panel(2);

        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.DONT);
        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.denied(), Decision.denied());
    }

    @Test
    void deny_refuses_every_grant_whatever_is_selected() {
        ApprovalPanel panel = panel(2);
        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.SESSION);
        defaultBox(panel, 1).doClick();
        combo(panel, "choice-1").setSelectedItem(ApprovalPanel.Choice.HOUR_1);

        press(panel, "deny");

        then(answer.get().grants()).containsExactly(Decision.denied(), Decision.denied());
    }

    @Test
    void closing_the_window_refuses_every_grant() {
        ApprovalPanel panel = panel(2);
        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.SESSION);

        panel.closed();

        then(answer.get().grants()).containsExactly(Decision.denied(), Decision.denied());
    }

    @Test
    void no_choice_is_without_a_limit() {
        ApprovalPanel panel = panel(2);

        for (String name : List.of("default-choice", "choice-0", "choice-1")) {
            then(labels(combo(panel, name))).containsExactlyElementsOf(ITEMS);
        }
        for (ApprovalPanel.Choice choice : ApprovalPanel.Choice.values()) {
            ApprovalPanel single = panel(1);
            combo(single, "choice-0").setSelectedItem(choice);
            press(single, "grant");
            Decision decision = answer.get().get(0);
            if (decision.lifetime() == Lifetime.DURATION) {
                then(decision.duration()).isLessThanOrEqualTo(Duration.ofHours(24));
            }
        }
    }

    @Test
    void a_request_with_one_grant_has_no_default_section_and_no_checkbox() {
        ApprovalPanel panel = panel(1);

        then(combo(panel, "default-choice")).isNull();
        then(defaultBox(panel, 0)).isNull();
        then(combo(panel, "choice-0").isEnabled()).isTrue();
        then(combo(panel, "choice-0").getSelectedItem()).isEqualTo(ApprovalPanel.Choice.ASK);
        then(labels(combo(panel, "choice-0"))).containsExactlyElementsOf(ITEMS);
    }

    @Test
    void granting_a_single_grant_without_changing_anything_accepts_it_as_ask() {
        ApprovalPanel panel = panel(1);

        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.granted(Lifetime.ASK));
    }

    @Test
    void the_question_of_an_expired_grant_has_no_default_section_and_no_checkbox() {
        GrantRequest request = new GrantRequest("UzzoCoder", "id", List.of("https:r:/"));
        ApprovalPanel panel = new ApprovalPanel(request, "Tool access expired",
            "The tool WebFetch wants to use an access that has expired", answer::set);

        then(combo(panel, "default-choice")).isNull();
        then(defaultBox(panel, 0)).isNull();
        then(labels(combo(panel, "choice-0"))).containsExactlyElementsOf(ITEMS);
    }

    private ApprovalPanel panel(String... resources) {
        return new ApprovalPanel(new GrantRequest("UzzoCoder", "id", List.of(resources)), answer::set);
    }

    @Test
    void a_maven_grant_offers_the_same_choices_as_the_others_and_follows_the_default() {
        ApprovalPanel panel = panel("fs:rw:/project", "process:e:mvn");

        then(labels(combo(panel, "choice-1"))).containsExactlyElementsOf(ITEMS);
        then(combo(panel, "choice-1").getSelectedItem()).isEqualTo(ApprovalPanel.Choice.ASK);
        then(defaultBox(panel, 1)).isNotNull();
        then(defaultBox(panel, 0)).isNotNull();
    }

    @Test
    void a_maven_grant_shows_its_description_and_warning() {
        ApprovalPanel panel = panel("process:e:mvn");

        then(find(panel, "grant-text-0", javax.swing.JTextArea.class).getText()).isEqualTo("Run Maven builds in the project");
        then(find(panel, "grant-warning-text-0", javax.swing.JTextArea.class).getText())
            .isEqualTo("Maven runs plugins and tests outside the sandbox: they can do anything your user can do on this computer.");
    }

    @Test
    void granting_without_touching_the_maven_grant_asks_every_time() {
        ApprovalPanel panel = panel("fs:rw:/project", "process:e:mvn");

        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.granted(Lifetime.ASK), Decision.granted(Lifetime.ASK));
    }

    @Test
    void the_maven_grant_follows_the_default() {
        ApprovalPanel panel = panel("fs:rw:/project", "process:e:mvn");

        combo(panel, "default-choice").setSelectedItem(ApprovalPanel.Choice.HOURS_24);
        then(combo(panel, "choice-1").getSelectedItem()).isEqualTo(ApprovalPanel.Choice.HOURS_24);
        press(panel, "grant");

        then(answer.get().grants())
            .containsExactly(Decision.grantedFor(Duration.ofHours(24)), Decision.grantedFor(Duration.ofHours(24)));
    }

    @Test
    void the_maven_grant_for_this_session() {
        ApprovalPanel panel = panel("fs:rw:/project", "process:e:mvn");

        defaultBox(panel, 1).doClick();
        combo(panel, "choice-1").setSelectedItem(ApprovalPanel.Choice.SESSION);
        press(panel, "grant");

        then(answer.get().grants()).containsExactly(Decision.granted(Lifetime.ASK), Decision.granted(Lifetime.SESSION));
    }
}
