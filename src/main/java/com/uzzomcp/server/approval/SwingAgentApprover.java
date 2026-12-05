package com.uzzomcp.server.approval;

import java.awt.GraphicsEnvironment;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asks the person at the server with a dialog, one request at a time and in order
 * (server/US-000027). Where no dialog can be shown, or it fails, the request is denied and a
 * warning is logged: the server keeps working.
 */
public final class SwingAgentApprover implements AgentApprover {

    /** Shows a request and returns the decision of the person. */
    @FunctionalInterface
    interface Presenter {
        Decisions present(GrantRequest request) throws Exception;
    }

    private static final Logger LOG = LoggerFactory.getLogger(SwingAgentApprover.class);

    private final Presenter presenter;
    private final BooleanSupplier headless;
    /** One thread: the requests wait for each other and are shown in the order they arrived. */
    private final ExecutorService queue = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "uzzo-approval");
        thread.setDaemon(true);
        return thread;
    });

    public SwingAgentApprover() {
        this(ApprovalDialog::show, GraphicsEnvironment::isHeadless);
    }

    SwingAgentApprover(Presenter presenter, BooleanSupplier headless) {
        this.presenter = presenter;
        this.headless = headless;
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

    /** The name of an agent is untrusted: no line breaks or control characters in the log. */
    private static String printable(String text) {
        return text == null ? "" : text.replaceAll("\\p{Cntrl}", " ");
    }
}
