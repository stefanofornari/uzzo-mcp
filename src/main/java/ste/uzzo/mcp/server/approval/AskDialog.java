package ste.uzzo.mcp.server.approval;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;

import ste.uzzo.mcp.server.sandbox.CallContext;
import ste.uzzo.mcp.server.sandbox.GrantDescription;

/**
 * The question of a tool call that uses an ask-every-time grant (sandbox/US-000034): which agent
 * and tool, what they want to do, allow it for this call or deny it. Closing the window or Escape
 * is deny. Agent and tool names come from outside: they are shown as they are, never as markup.
 */
final class AskDialog {

    private static final Color ACCENT = new Color(0x2F6FDE);
    private static final Color WARNING_FILL = new Color(0xFFF5DB);
    private static final Color WARNING_LINE = new Color(0xEDB84A);
    private static final Color WARNING_TEXT = new Color(0x7A4B00);
    private static final Color MUTED = new Color(0x6B7280);
    private static final int TEXT_WIDTH = 376;

    private AskDialog() {
    }

    static boolean show(CallContext call, String resource) throws Exception {
        AtomicBoolean allowed = new AtomicBoolean(false);
        SwingUtilities.invokeAndWait(() -> {
            ApprovalDialog.chooseLook();
            JDialog dialog = new JDialog((Frame) null, "Tool access request", true);
            dialog.setContentPane(panel(call, GrantDescription.of(resource), answer -> {
                allowed.set(answer);
                dialog.dispose();
            }, dialog));
            dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            dialog.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent event) {
                    dialog.dispose();
                }
            });
            dialog.getRootPane().registerKeyboardAction((ActionEvent event) -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.setAlwaysOnTop(true);
            dialog.setResizable(false);
            for (int pass = 0, height = -1; pass < 5 && height != dialog.getContentPane().getPreferredSize().height; pass++) {
                height = dialog.getContentPane().getPreferredSize().height;
                dialog.pack();
                dialog.validate();
            }
            dialog.setLocationRelativeTo(null);
            dialog.setVisible(true); // modal: returns when the dialog is disposed
        });
        return allowed.get();
    }

    private static JPanel panel(CallContext call, GrantDescription what, java.util.function.Consumer<Boolean> answer,
            JDialog dialog) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setName("ask");
        panel.setBackground(Color.WHITE);
        panel.setBorder(new EmptyBorder(22, 24, 20, 24));

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        JPanel header = new JPanel(new BorderLayout(14, 0));
        header.setOpaque(false);
        header.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        JLabel icon = new JLabel(Icons.shield(40, ACCENT));
        icon.setVerticalAlignment(JLabel.TOP);
        header.add(icon, BorderLayout.WEST);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel title = literal("Tool access request", Font.PLAIN, 1f, MUTED);
        JLabel agent = literal(call.agentName() == null ? "An agent" : call.agentName(), Font.BOLD, 6f, null);
        JLabel tool = literal(call.toolName() == null ? "a tool" : "tool " + call.toolName(), Font.PLAIN, -1f, MUTED);
        tool.setFont(new Font(Font.MONOSPACED, Font.PLAIN, base().getSize() - 1));
        text.add(title);
        text.add(Box.createVerticalStrut(2));
        text.add(agent);
        text.add(Box.createVerticalStrut(3));
        text.add(tool);
        header.add(text, BorderLayout.CENTER);
        body.add(header);
        body.add(Box.createVerticalStrut(18));

        JLabel wants = literal("THE TOOL WANTS TO", Font.BOLD, -2f, MUTED);
        body.add(wants);
        body.add(Box.createVerticalStrut(8));

        ApprovalPanel.Card card = new ApprovalPanel.Card(new Color(0xF4F6FA), new Color(0xDDE2EC));
        card.setLayout(new BorderLayout(12, 0));
        card.setBorder(new EmptyBorder(12, 14, 12, 14));
        card.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        JLabel kind = new JLabel(what.kind() == GrantDescription.Kind.FILES ? Icons.folder(26, ACCENT)
            : what.kind() == GrantDescription.Kind.USER_INFO ? Icons.person(26, new Color(0x7C4DCC))
            : Icons.globe(26, new Color(0x1B8A5A)));
        kind.setVerticalAlignment(JLabel.TOP);
        card.add(kind, BorderLayout.WEST);
        JPanel inner = new JPanel();
        inner.setOpaque(false);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        JTextArea words = wrapped(what.text(), TEXT_WIDTH);
        words.setFont(words.getFont().deriveFont(Font.BOLD));
        inner.add(words);
        if (what.warning() != null) {
            inner.add(Box.createVerticalStrut(8));
            ApprovalPanel.Card warning = new ApprovalPanel.Card(WARNING_FILL, WARNING_LINE);
            warning.setLayout(new BorderLayout(8, 0));
            warning.setBorder(new EmptyBorder(7, 9, 7, 9));
            warning.setAlignmentX(JComponent.LEFT_ALIGNMENT);
            JLabel sign = new JLabel(Icons.warning(16, WARNING_TEXT));
            sign.setVerticalAlignment(JLabel.TOP);
            warning.add(sign, BorderLayout.WEST);
            JTextArea message = wrapped(what.warning(), TEXT_WIDTH - 42);
            message.setForeground(WARNING_TEXT);
            message.setFont(message.getFont().deriveFont(base().getSize2D() - 1f));
            warning.add(message, BorderLayout.CENTER);
            inner.add(warning);
        }
        card.add(inner, BorderLayout.CENTER);
        body.add(card);
        body.add(Box.createVerticalStrut(8));
        JLabel scope = literal("This answer applies to this call only: the next call asks again.", Font.PLAIN, -1f, MUTED);
        body.add(scope);
        panel.add(body, BorderLayout.CENTER);

        JButton deny = new JButton("Deny");
        deny.setName("deny");
        JButton allow = new JButton("Allow for this call");
        allow.setName("allow");
        deny.addActionListener(event -> answer.accept(false));
        allow.addActionListener(event -> answer.accept(true));
        deny.putClientProperty("JButton.buttonType", "roundRect");
        allow.putClientProperty("JButton.buttonType", "roundRect");
        allow.setPreferredSize(new Dimension(Math.max(150, allow.getPreferredSize().width), allow.getPreferredSize().height + 6));
        deny.setPreferredSize(new Dimension(Math.max(96, deny.getPreferredSize().width), deny.getPreferredSize().height + 6));
        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.setBorder(new EmptyBorder(18, 0, 0, 0));
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.X_AXIS));
        buttons.add(Box.createHorizontalGlue());
        buttons.add(deny);
        buttons.add(Box.createHorizontalStrut(10));
        buttons.add(allow);
        panel.add(buttons, BorderLayout.SOUTH);
        dialog.getRootPane().setDefaultButton(allow);
        return panel;
    }

    private static JLabel literal(String text, int style, float sizeDelta, Color color) {
        JLabel label = new JLabel(text);
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setFont(base().deriveFont(style, base().getSize2D() + sizeDelta));
        if (color != null) {
            label.setForeground(color);
        }
        label.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        return label;
    }

    /** Text that wraps at {@code width}; its height is worked out for that width. */
    private static JTextArea wrapped(String text, int width) {
        JTextArea area = new JTextArea(text) {
            @Override
            public Dimension getPreferredSize() {
                setSize(width, Short.MAX_VALUE);
                return new Dimension(width, super.getPreferredSize().height);
            }
        };
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setBackground(new Color(0, 0, 0, 0));
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(null);
        area.setFont(base());
        area.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        return area;
    }

    private static Font base() {
        Font font = UIManager.getFont("Label.font");
        return font == null ? new JLabel().getFont() : font;
    }
}
