package ste.uzzo.mcp.server.indexer;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Collects what the indexer logs, as "LEVEL message" lines, at the level asked for. */
final class LogRecorder extends Handler implements AutoCloseable {

    private final Logger logger = Logger.getLogger(ProjectIndexes.class.getName());
    private final Level previous = logger.getLevel();
    private final List<String> lines = new CopyOnWriteArrayList<>();

    LogRecorder(Level level) {
        logger.setLevel(level);
        setLevel(Level.ALL);
        logger.addHandler(this);
    }

    List<String> lines() {
        return List.copyOf(lines);
    }

    @Override
    public void publish(LogRecord record) {
        String thrown = record.getThrown() == null ? "" : " " + record.getThrown();
        lines.add(record.getLevel().getName() + " " + new SimpleFormatter().formatMessage(record) + thrown);
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
        logger.removeHandler(this);
        logger.setLevel(previous);
    }
}
