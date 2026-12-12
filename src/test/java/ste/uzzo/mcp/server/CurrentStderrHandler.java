package ste.uzzo.mcp.server;

import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;

/** A console handler that writes to the System.err of the moment, which tests replace to capture the output. */
public class CurrentStderrHandler extends Handler {

    private final SimpleFormatter formatter = new SimpleFormatter();

    @Override
    public void publish(LogRecord record) {
        if (isLoggable(record)) {
            System.err.print(formatter.format(record));
        }
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
    }
}
