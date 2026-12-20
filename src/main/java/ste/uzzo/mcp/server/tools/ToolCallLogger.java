package ste.uzzo.mcp.server.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs every tool call at INFO level: when it starts, and when it ends with a status, the
 * duration and, for a denied or failed call, the reason (server/US-000020).
 * <p>
 * No tool output and no stack trace is logged at INFO. The stack trace of a denial is logged at DEBUG, on its
 * own entry, to find which code asked for the denied permission; it is off by default.
 */
final class ToolCallLogger {

    enum Status { OK, DENIED, FAILED }

    private static final Logger LOG = LoggerFactory.getLogger(ToolCallLogger.class);
    private static final int MAX_REASON = 500;

    private ToolCallLogger() {
    }

    private static final long SLOW_SECONDS = 10;
    private static final java.util.concurrent.ScheduledExecutorService WATCHDOG =
        java.util.concurrent.Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "tool-call-watchdog");
            thread.setDaemon(true);
            return thread;
        });

    /** Reports a call that is still running, with the stack of its thread, until it finishes. */
    static java.util.concurrent.ScheduledFuture<?> watch(String tool, Thread caller, long startNanos) {
        return WATCHDOG.scheduleAtFixedRate(() -> {
            StringBuilder stack = new StringBuilder();
            StackTraceElement[] frames = caller.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, 15); i++) {
                stack.append("\n    at ").append(frames[i]);
            }
            LOG.warn("Tool call still running: {} after {}ms, thread {} is {}{}", tool,
                (System.nanoTime() - startNanos) / 1_000_000, caller.getName(), caller.getState(), stack);
        }, SLOW_SECONDS, SLOW_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
    }

    static void started(String tool) {
        LOG.info("Tool call started: {}", tool);
    }

    static void finished(String tool, Status status, long startNanos, String reason) {
        long millis = (System.nanoTime() - startNanos) / 1_000_000;
        if (reason == null) {
            LOG.info("Tool call finished: {} status={} duration={}ms", tool, status, millis);
        } else {
            LOG.info("Tool call finished: {} status={} duration={}ms reason={}", tool, status, millis, oneLine(reason));
        }
    }

    /** The exception of a denied call with its stack trace: it shows which code asked for the permission. DEBUG only. */
    static void denied(String tool, Throwable error) {
        LOG.debug("Tool call denied: {}, stack trace of the denial", tool, error);
    }

    /** The failure with its stack trace, for DEBUG only: the stack trace of a call is never logged at INFO. */
    static void failure(String tool, Throwable error) {
        LOG.debug("Tool call failed: {}", tool, error);
    }

    static String oneLine(String reason) {
        String line = reason.replaceAll("\\s+", " ").trim();
        return line.length() > MAX_REASON ? line.substring(0, MAX_REASON) + "..." : line;
    }
}
