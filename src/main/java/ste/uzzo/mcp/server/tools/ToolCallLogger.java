package ste.uzzo.mcp.server.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs every tool call at INFO level: when it starts, and when it ends with a status, the
 * duration and, for a denied or failed call, the reason (server/US-000020).
 * <p>
 * No tool output and no stack trace is logged.
 */
final class ToolCallLogger {

    enum Status { OK, DENIED, FAILED }

    private static final Logger LOG = LoggerFactory.getLogger(ToolCallLogger.class);
    private static final int MAX_REASON = 500;

    private ToolCallLogger() {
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

    private static String oneLine(String reason) {
        String line = reason.replaceAll("\\s+", " ").trim();
        return line.length() > MAX_REASON ? line.substring(0, MAX_REASON) + "..." : line;
    }
}
