package ste.uzzo.mcp.server.rpc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.util.function.BiConsumer;

import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

/**
 * A response that hands what is sent to a sink while the client gets it unchanged. An SSE
 * stream gives one entry for each event, as soon as it is flushed; any other body one entry at
 * the end. A response with no body gives one entry with an empty text.
 */
final class TeeResponse extends HttpServletResponseWrapper implements AsyncListener, WireText {

    private final BiConsumer<HttpServletResponse, String> sink;
    private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
    private ServletOutputStream out;
    private PrintWriter writer;
    private boolean emitted;

    TeeResponse(HttpServletResponse response, BiConsumer<HttpServletResponse, String> sink) {
        super(response);
        this.sink = sink;
    }

    @Override
    public synchronized ServletOutputStream getOutputStream() throws IOException {
        if (out == null) {
            out = new Copying(super.getOutputStream());
        }
        return out;
    }

    @Override
    public synchronized PrintWriter getWriter() throws IOException {
        if (writer == null) {
            writer = new PrintWriter(new OutputStreamWriter(getOutputStream(), charsetOf(getCharacterEncoding())));
        }
        return writer;
    }

    /** Hands to the sink the complete events pending; with {@code last}, whatever is left too. */
    synchronized void emit(boolean last) {
        if (writer != null) {
            writer.flush(); // reaches drain() through the stream
        }
        drain(last);
    }

    private synchronized void drain(boolean last) {
        boolean sse = String.valueOf(getContentType()).startsWith("text/event-stream");
        String text = new String(pending.toByteArray(), charsetOf(getCharacterEncoding()));
        int upTo = last ? text.length() : sse ? endOfLastEvent(text) : 0;
        if (upTo == 0 && !(last && !emitted)) {
            return;
        }
        pending.reset();
        pending.writeBytes(text.substring(upTo).getBytes(charsetOf(getCharacterEncoding())));
        emitted = true;
        if (!sse) {
            sink.accept(this, text.substring(0, upTo));
            return;
        }
        String ready = text.substring(0, upTo);
        boolean any = false;
        for (String event : ready.split("\r?\n\r?\n")) {
            if (!event.isBlank()) {
                sink.accept(this, event);
                any = true;
            }
        }
        if (!any && last && ready.isBlank()) {
            sink.accept(this, "");
        }
    }

    private int endOfLastEvent(String text) {
        int lf = text.lastIndexOf("\n\n");
        int crlf = text.lastIndexOf("\r\n\r\n");
        return Math.max(lf < 0 ? 0 : lf + 2, crlf < 0 ? 0 : crlf + 4);
    }

    @Override public void onComplete(AsyncEvent event) { emit(true); }
    @Override public void onTimeout(AsyncEvent event) { }
    @Override public void onError(AsyncEvent event) { }
    @Override public void onStartAsync(AsyncEvent event) { }

    private final class Copying extends ServletOutputStream {
        private final ServletOutputStream target;

        Copying(ServletOutputStream target) {
            this.target = target;
        }

        @Override
        public void write(int b) throws IOException {
            synchronized (TeeResponse.this) { pending.write(b); }
            target.write(b);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            synchronized (TeeResponse.this) { pending.write(b, off, len); }
            target.write(b, off, len);
        }

        @Override
        public void flush() throws IOException {
            target.flush();
            drain(false);
        }

        @Override
        public void close() throws IOException {
            target.close();
            drain(true);
        }

        @Override public boolean isReady() { return target.isReady(); }
        @Override public void setWriteListener(WriteListener listener) { target.setWriteListener(listener); }
    }
}
