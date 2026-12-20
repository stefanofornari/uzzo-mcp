package ste.uzzo.mcp.server.approval;

import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;

import ste.uzzo.mcp.server.sandbox.CallContext;
import ste.uzzo.mcp.server.sandbox.ToolAccessApprover.Renewal;

/**
 * The window of a request: a modal dialog on top of the other windows (server/US-000027).
 * It looks like FlatLaf when that is on the class path, and like the best look of the JDK otherwise.
 */
final class ApprovalDialog {

    private static boolean lookChosen;

    private ApprovalDialog() {
    }

    /** Shows the request and waits for the person to decide; closing the window or Escape is deny. */
    static Decisions show(GrantRequest request) throws Exception {
        return show(request, "Agent access request", "Access request", "This agent asks for");
    }

    /**
     * The question of a tool call that uses a timed grant that has expired, with the choices of the
     * request: Don't Allow, Ask me every time, This session and the fixed times from 5 minutes to 24 hours (sandbox/US-000046).
     */
    static Optional<Renewal> renew(CallContext call, String resource) throws Exception {
        GrantRequest request = new GrantRequest(call.agentName() == null ? "An agent" : call.agentName(),
            call.agentId() == null ? "" : call.agentId(), List.of(resource));
        String tool = call.toolName() == null ? "a tool" : "The tool " + call.toolName();
        Decision decision = show(request, "Tool access expired", "Access expired",
            tool + " wants to use an access that has expired").get(0);
        return decision.granted() ? Optional.of(new Renewal(decision.lifetime(), decision.duration())) : Optional.empty();
    }

    private static Decisions show(GrantRequest request, String windowTitle, String heading, String section) throws Exception {
        AtomicReference<Decisions> decision = new AtomicReference<>(Decisions.denied(request));
        SwingUtilities.invokeAndWait(() -> {
            chooseLook();
            JDialog dialog = new JDialog((Frame) null, windowTitle, true);
            ApprovalPanel panel = new ApprovalPanel(request, heading, section, answer -> {
                decision.set(answer);
                dialog.dispose();
            });
            dialog.setContentPane(panel);
            dialog.getRootPane().setDefaultButton(panel.defaultButton());
            dialog.getRootPane().registerKeyboardAction(
                (ActionEvent event) -> panel.closed(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            dialog.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent event) {
                    panel.closed();
                }
            });
            dialog.setAlwaysOnTop(true);
            dialog.setResizable(false);
            // a wrapping text area knows its height only once it has a width: lay out, then size again
            for (int pass = 0, height = -1; pass < 5 && height != panel.getPreferredSize().height; pass++) {
                height = panel.getPreferredSize().height;
                dialog.pack();
                dialog.validate();
            }
            dialog.setLocationRelativeTo(null);
            dialog.setVisible(true); // modal: returns when the dialog is disposed
        });
        return decision.get();
    }

    /** FlatLaf if it is there, then Nimbus: the plain Swing look is not what this dialog should have. */
    static synchronized void chooseLook() {
        if (lookChosen) {
            return;
        }
        lookChosen = true;
        for (String look : new String[] {"com.formdev.flatlaf.FlatLightLaf", "javax.swing.plaf.nimbus.NimbusLookAndFeel"}) {
            try {
                UIManager.setLookAndFeel(look);
                return;
            } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException | RuntimeException e) {
                // the next one
            }
        }
    }
}
