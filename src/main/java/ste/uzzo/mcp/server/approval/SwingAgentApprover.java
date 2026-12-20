package ste.uzzo.mcp.server.approval;

import java.awt.GraphicsEnvironment;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import ste.uzzo.mcp.server.sandbox.CallContext;
import ste.uzzo.mcp.server.sandbox.ToolAccessApprover;
import ste.uzzo.mcp.server.sandbox.ToolAccessApprover.Renewal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asks the person at the server with a dialog, one request at a time and in order
 * (server/US-000027). Where no dialog can be shown, or it fails, the request is denied and a
 * warning is logged: the server keeps working.
 */
public final class SwingAgentApprover implements AgentApprover, ToolAccessApprover {

    /** Shows a request and returns the decision of the person. */
    @FunctionalInterface
    interface Presenter {
        Decisions present(GrantRequest request) throws Exception;
    }

    /** Shows the question of a tool call that uses an ask-every-time grant (sandbox/US-000034). */
    @FunctionalInterface
    interface Asker {
        boolean ask(CallContext call, String resource) throws Exception;
    }

    /** Shows the question of a tool call that uses a timed grant that has expired (sandbox/US-000046). */
    @FunctionalInterface
    interface Renewer {
        Optional<Renewal> renew(CallContext call, String resource) throws Exception;
    }

    private static final Logger LOG = LoggerFactory.getLogger(SwingAgentApprover.class);

    private final Presenter presenter;
    private final Asker asker;
    private final Renewer renewer;
    private final BooleanSupplier headless;
    /**
     * One thread: the requests wait for each other and are shown in the order they arrived. The thread
     * is started now, by the thread that creates the approver, and not by the first tool call that
     * asks: a thread inherits the call context of its creator.
     */
    private final ThreadPoolExecutor queue = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
        new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "uzzo-approval");
            thread.setDaemon(true);
            return thread;
        });

    public SwingAgentApprover() {
        this(ApprovalDialog::show, AskDialog::show, ApprovalDialog::renew, GraphicsEnvironment::isHeadless);
    }

    SwingAgentApprover(Presenter presenter, BooleanSupplier headless) {
        this(presenter, (call, resource) -> false, headless);
    }

    SwingAgentApprover(Presenter presenter, Asker asker, BooleanSupplier headless) {
        this(presenter, asker, (call, resource) -> Optional.empty(), headless);
    }

    SwingAgentApprover(Presenter presenter, Asker asker, Renewer renewer, BooleanSupplier headless) {
        this.presenter = presenter;
        this.asker = asker;
        this.renewer = renewer;
        this.headless = headless;
        queue.prestartCoreThread();
    }

    @Override
    public Decisions decide(GrantRequest request) {
        if (headless.getAsBoolean()) {
            LOG.warn("Request of agent '{}' denied: no display to show the dialog on", printable(request.agentName()));
            return Decisions.denied(request);
        }
        try {
            return queue.submit(() -> presenter.present(request)).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.warn("Request of agent '{}' denied: interrupted while waiting for the decision", printable(request.agentName()));
        } catch (ExecutionException | RuntimeException e) {
            LOG.warn("Request of agent '{}' denied: the dialog could not be shown: {}", printable(request.agentName()),
                String.valueOf(e.getCause() == null ? e : e.getCause()));
        }
        return Decisions.denied(request);
    }

    /**
     * Asks whether the call may use the grant: one question at a time with the requests of
     * registration. Where nobody can be asked, the answer is no and a warning is logged.
     */
    @Override
    public boolean allow(CallContext call, String resource) {
        if (headless.getAsBoolean()) {
            LOG.warn("Access '{}' of tool '{}' denied: no display to show the dialog on", resource, printable(call.toolName()));
            return false;
        }
        try {
            return queue.submit(() -> asker.ask(call, resource)).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.warn("Access '{}' of tool '{}' denied: interrupted while waiting for the decision", resource, printable(call.toolName()));
        } catch (ExecutionException | RuntimeException e) {
            LOG.warn("Access '{}' of tool '{}' denied: the dialog could not be shown: {}", resource, printable(call.toolName()),
                String.valueOf(e.getCause() == null ? e : e.getCause()));
        }
        return false;
    }

    /**
     * Asks whether to renew a grant whose time is over, and for how long: one question at a time with
     * the others. Where nobody can be asked, the answer is no and a warning is logged.
     */
    @Override
    public Optional<Renewal> renew(CallContext call, String resource) {
        if (headless.getAsBoolean()) {
            LOG.warn("Expired access '{}' of tool '{}' denied: no display to show the dialog on", resource, printable(call.toolName()));
            return Optional.empty();
        }
        try {
            return queue.submit(() -> renewer.renew(call, resource)).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.warn("Expired access '{}' of tool '{}' denied: interrupted while waiting for the decision", resource, printable(call.toolName()));
        } catch (ExecutionException | RuntimeException e) {
            LOG.warn("Expired access '{}' of tool '{}' denied: the dialog could not be shown: {}", resource, printable(call.toolName()),
                String.valueOf(e.getCause() == null ? e : e.getCause()));
        }
        return Optional.empty();
    }

    /** The name of an agent is untrusted: no line breaks or control characters in the log. */
    private static String printable(String text) {
        return text == null ? "" : text.replaceAll("\\p{Cntrl}", " ");
    }
}
