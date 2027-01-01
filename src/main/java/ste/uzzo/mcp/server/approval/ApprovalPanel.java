package ste.uzzo.mcp.server.approval;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;

import ste.uzzo.mcp.server.sandbox.GrantDescription;
import ste.uzzo.mcp.server.sandbox.Lifetime;
import ste.lazyjava.safe.Safe;
import ste.lloop.Loop;

/**
 * What the person sees when an agent asks for grants (server/US-000027): who asks, what for in
 * plain words, what to do with each (allow it never, every time, for the session or for a
 * fixed time from 5 minutes to 24 hours: server/US-000033), and the two answers. With two or more
 * grants there is a default choice on top and each grant follows it until the person unchecks its
 * "Default" box and sets a choice of its own (server/US-000047). The Maven grant is decided like the
 * others, with its warning on the card (server/US-000058). The panel does not depend on a
 * window, so it is also tested without a display. It reports the decision once.
 * <p>
 * The agent name and id come from the agent: they are shown as they are, never as markup.
 */
final class ApprovalPanel extends JPanel implements Safe {

    private static final Color ACCENT = new Color(0x2F6FDE);
    private static final Color WARNING_FILL = new Color(0xFFF5DB);
    private static final Color WARNING_LINE = new Color(0xEDB84A);
    private static final Color WARNING_TEXT = new Color(0x7A4B00);

    /** What the person can choose for a grant: every option has a limit, the longest is 24 hours. */
    enum Choice {
        DONT("Don't Allow"), ASK("Ask me every time"), SESSION("This session"),
        MINUTES_5("For 5 minutes", Duration.ofMinutes(5)), MINUTES_30("For 30 minutes", Duration.ofMinutes(30)),
        HOUR_1("For 1 hour", Duration.ofHours(1)), HOURS_8("For 8 hours", Duration.ofHours(8)),
        HOURS_24("For 24 hours", Duration.ofHours(24));

        private final String label;
        private final Duration duration;

        Choice(String label) {
            this(label, null);
        }

        Choice(String label, Duration duration) {
            this.label = label;
            this.duration = duration;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final GrantRequest request;
    private final String heading;
    private final String section;
    private final Consumer<Decisions> answer;
    private final boolean several;
    private final JComboBox<Choice> defaultChoice = new JComboBox<>(Choice.values());
    private final List<JComboBox<Choice>> choices = new ArrayList<>();
    private final List<JCheckBox> followsDefault = new ArrayList<>(); // null for a grant that never follows the default
    private final JButton deny = new JButton("Deny");
    private final JButton grant = new JButton("Grant");
    private boolean answered;

    ApprovalPanel(GrantRequest request, Consumer<Decisions> answer) {
        this(request, "Access request", "This agent asks for", answer);
    }

    /** With its own words, for the question of an expired grant (sandbox/US-000046). */
    ApprovalPanel(GrantRequest request, String heading, String section, Consumer<Decisions> answer) {
        super(new BorderLayout());
        this.request = request;
        this.heading = heading;
        this.section = section;
        this.answer = answer;
        this.several = request.grants().size() > 1;
        setName("approval");
        setBackground(Color.WHITE);
        setBorder(new EmptyBorder(22, 24, 20, 24));

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(header(request));
        body.add(Box.createVerticalStrut(18));
        if (several) {
            body.add(sectionTitle("Default"));
            body.add(Box.createVerticalStrut(8));
            body.add(defaultCard());
            body.add(Box.createVerticalStrut(18));
        }
        body.add(sectionTitle(section));
        body.add(Box.createVerticalStrut(8));
        Loop.on(request.grants()).loop((number, resource) -> {
            body.add(card(GrantDescription.of(resource), number));
            body.add(Box.createVerticalStrut(8));
        });
        add(body, BorderLayout.CENTER);
        add(buttons(), BorderLayout.SOUTH);
    }

    /** The default button: what Enter does. */
    JButton defaultButton() {
        return grant;
    }

    private JComponent header(GrantRequest request) {
        JPanel header = new JPanel(new BorderLayout(14, 0));
        header.setOpaque(false);
        header.setAlignmentX(LEFT_ALIGNMENT);
        JLabel icon = new JLabel(Icons.shield(40, ACCENT));
        icon.setVerticalAlignment(JLabel.TOP);
        header.add(icon, BorderLayout.WEST);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel title = literal(heading, "title");
        title.setFont(title.getFont().deriveFont(Font.PLAIN, base().getSize2D() + 1f));
        title.setForeground(muted());
        JLabel name = literal(request.agentName(), "agentName");
        name.setFont(name.getFont().deriveFont(Font.BOLD, base().getSize2D() + 6f));
        JLabel id = literal(request.agentId(), "agentId");
        id.setFont(new Font(Font.MONOSPACED, Font.PLAIN, base().getSize() - 1));
        id.setForeground(muted());
        text.add(title);
        text.add(Box.createVerticalStrut(2));
        text.add(name);
        text.add(Box.createVerticalStrut(3));
        text.add(id);
        header.add(text, BorderLayout.CENTER);
        return header;
    }

    private JComponent card(GrantDescription description, int number) {
        Card card = new Card(new Color(0xF4F6FA), new Color(0xDDE2EC));
        card.setName("grant-" + number);
        card.setLayout(new BorderLayout(12, 0));
        card.setBorder(new EmptyBorder(12, 14, 12, 14));
        card.setAlignmentX(LEFT_ALIGNMENT);

        JLabel icon = new JLabel(switch (description.kind()) {
            case FILES -> Icons.folder(26, ACCENT);
            case USER_INFO -> Icons.person(26, new Color(0x7C4DCC));
            case PROCESS -> Icons.warning(26, new Color(0xC2410C));
            default -> Icons.globe(26, new Color(0x1B8A5A));
        });
        icon.setVerticalAlignment(JLabel.TOP);
        card.add(icon, BorderLayout.WEST);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JTextArea what = wrapped(description.text(), "grant-text-" + number, 376);
        what.setFont(what.getFont().deriveFont(Font.BOLD));
        text.add(what);
        safe(description.warning(), message -> {
            text.add(Box.createVerticalStrut(8));
            text.add(warning(message, number));
        });
        text.add(Box.createVerticalStrut(10));
        text.add(chooser(number));
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    private JComponent warning(String message, int number) {
        Card warning = new Card(WARNING_FILL, WARNING_LINE);
        warning.setName("grant-warning-" + number);
        warning.setLayout(new BorderLayout(8, 0));
        warning.setBorder(new EmptyBorder(7, 9, 7, 9));
        warning.setAlignmentX(LEFT_ALIGNMENT);
        JLabel icon = new JLabel(Icons.warning(16, WARNING_TEXT));
        icon.setVerticalAlignment(JLabel.TOP);
        warning.add(icon, BorderLayout.WEST);
        JTextArea text = wrapped(message, "grant-warning-text-" + number, 334);
        text.setForeground(WARNING_TEXT);
        text.setFont(text.getFont().deriveFont(base().getSize2D() - 1f));
        warning.add(text, BorderLayout.CENTER);
        return warning;
    }

    /** The choice for every grant that follows the default (server/US-000047). */
    private JComponent defaultCard() {
        defaultChoice.setName("default-choice");
        defaultChoice.setSelectedItem(Choice.ASK); // the narrowest that works: nothing is allowed silently
        defaultChoice.addActionListener(event -> showDefault());

        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.add(defaultChoice);
        row.add(Box.createHorizontalStrut(10));
        JLabel note = literal("for every grant with Default checked", "default-note");
        note.setForeground(muted());
        row.add(note);
        row.add(Box.createHorizontalGlue());

        Card card = new Card(new Color(0xF4F6FA), new Color(0xDDE2EC));
        card.setName("default");
        card.setLayout(new BorderLayout());
        card.setBorder(new EmptyBorder(12, 14, 12, 14));
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.add(row, BorderLayout.CENTER);
        return card;
    }

    /** What the grants that follow the default show: the default. A grant with a choice of its own keeps it. */
    private void showDefault() {
        Loop.on(followsDefault).loop((i, follows) -> {
            if (follows != null && follows.isSelected()) {
                choices.get(i).setSelectedItem(defaultChoice.getSelectedItem());
            }
        });
    }

    /**
     * The choice for one grant: what it allows and, for how long. With several grants it follows the
     * default until the person unchecks "Default".
     */
    private JComponent chooser(int number) {
        JComboBox<Choice> choice = new JComboBox<>(Choice.values());
        choice.setName("choice-" + number);
        choice.setSelectedItem(Choice.ASK); // the narrowest that works: nothing is allowed silently
        choices.add(choice);

        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.setAlignmentX(LEFT_ALIGNMENT);
        if (several) {
            JCheckBox box = new JCheckBox("Default", true);
            box.setName("default-" + number);
            box.setOpaque(false);
            choice.setEnabled(false);
            box.addActionListener(event -> {
                choice.setEnabled(!box.isSelected());
                if (box.isSelected()) {
                    choice.setSelectedItem(defaultChoice.getSelectedItem());
                }
            });
            followsDefault.add(box);
            row.add(box);
            row.add(Box.createHorizontalStrut(10));
        }
        row.add(choice);
        row.add(Box.createHorizontalGlue());
        return row;
    }

    private JComponent buttons() {
        deny.setName("deny");
        grant.setName("grant");
        deny.addActionListener(event -> decide(Decisions.denied(request)));
        grant.addActionListener(event -> decide(chosen()));
        grant.putClientProperty("JButton.buttonType", "roundRect"); // FlatLaf, ignored by other looks
        deny.putClientProperty("JButton.buttonType", "roundRect");
        grant.setPreferredSize(new Dimension(Math.max(96, grant.getPreferredSize().width), grant.getPreferredSize().height + 6));
        deny.setPreferredSize(new Dimension(Math.max(96, deny.getPreferredSize().width), deny.getPreferredSize().height + 6));

        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(18, 0, 0, 0));
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.add(Box.createHorizontalGlue());
        row.add(deny);
        row.add(Box.createHorizontalStrut(10));
        row.add(grant);
        return row;
    }

    /** The decisions the controls say, with the default for the grants that follow it: always with a limit, and never more than 24 hours. */
    private Decisions chosen() {
        List<Decision> decisions = new ArrayList<>();
        for (int i = 0; i < choices.size(); i++) {
            boolean follows = several && followsDefault.get(i) != null && followsDefault.get(i).isSelected();
            Choice choice = (Choice) (follows ? defaultChoice : choices.get(i)).getSelectedItem();
            decisions.add(switch (choice) {
                case DONT -> Decision.denied();
                case ASK -> Decision.granted(Lifetime.ASK);
                case SESSION -> Decision.granted(Lifetime.SESSION);
                default -> Decision.grantedFor(choice.duration);
            });
        }
        return new Decisions(decisions);
    }

    private void decide(Decisions decision) {
        if (!answered) {
            answered = true;
            answer.accept(decision);
        }
    }

    /** Closing the window is an answer too, and it is no. */
    void closed() {
        decide(Decisions.denied(request));
    }

    /** A label that shows its text as it is, even when it looks like HTML. */
    private JLabel literal(String text, String name) {
        JLabel label = new JLabel(text);
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setName(name);
        label.setToolTipText(null);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    /** Text that wraps at {@code width}: its height is worked out for that width, not for the width it has when it is first sized. */
    private JTextArea wrapped(String text, String name, int width) {
        JTextArea area = new JTextArea(text) {
            @Override
            public Dimension getPreferredSize() {
                setSize(width, Short.MAX_VALUE);
                return new Dimension(width, super.getPreferredSize().height);
            }
        };
        area.setName(name);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setBackground(new Color(0, 0, 0, 0)); // Nimbus paints the background even when not opaque
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(null);
        area.setFont(base());
        area.setAlignmentX(LEFT_ALIGNMENT);
        return area;
    }

    private JLabel sectionTitle(String text) {
        JLabel label = literal(text.toUpperCase(), "section-" + text.toLowerCase().replace(' ', '-'));
        label.setFont(base().deriveFont(Font.BOLD, base().getSize2D() - 2f));
        label.setForeground(muted());
        return label;
    }

    private static Font base() {
        Font font = UIManager.getFont("Label.font");
        return font == null ? new JLabel().getFont() : font;
    }

    private static Color muted() {
        return new Color(0x6B7280);
    }

    /** A rounded box. */
    static final class Card extends JPanel {

        private final Color fill;
        private final Color line;

        Card(Color fill, Color line) {
            this.fill = fill;
            this.line = line;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(fill);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g.setColor(line);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
