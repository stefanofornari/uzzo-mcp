package ste.uzzo.mcp.server.rpc;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.BDDAssertions.then;

/** The RPC traffic on the wire is logged to ste.uzzo.mcp.server.rpc at DEBUG (server/US-000045). */
class RpcLogFilterTest {

    private final List<String> log = new ArrayList<>();
    private final Handler handler = new Handler() {
        @Override public void publish(LogRecord record) {
            log.add(new java.util.logging.SimpleFormatter().formatMessage(record));
        }
        @Override public void flush() { }
        @Override public void close() { }
    };
    // held by the test: JUL keeps loggers weakly
    private final Logger logger = Logger.getLogger(RpcLogFilter.LOGGER);
    private final RpcLogFilter filter = new RpcLogFilter("/mcp");

    @BeforeEach
    void capture() {
        logger.setLevel(Level.FINE);
        logger.addHandler(handler);
    }

    @AfterEach
    void release() {
        logger.removeHandler(handler);
        logger.setLevel(null);
    }

    @Test
    void a_request_and_its_response_are_logged_with_the_session() throws Exception {
        MockHttpServletRequest request = post("/mcp", "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\"}");
        request.addHeader("Mcp-Session-Id", "S1");

        MockHttpServletResponse response = run(request, (req, res) -> {
            res.setContentType("application/json");
            res.getWriter().write("{\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{}}");
        });

        then(response.getContentAsString()).isEqualTo("{\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{}}");
        then(log).containsExactly(
            "RPC <- POST /mcp session=S1 {\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\"}",
            "RPC -> POST /mcp status=200 session=S1 {\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{}}");
    }

    @Test
    void the_application_still_reads_the_body() throws Exception {
        MockHttpServletResponse response = run(post("/mcp", "hello"), (req, res) ->
            res.getWriter().write(new String(req.getInputStream().readAllBytes())));

        then(response.getContentAsString()).isEqualTo("hello");
    }

    @Test
    void the_session_opened_by_the_response_is_logged() throws Exception {
        run(post("/mcp", "{}"), (req, res) -> {
            res.setHeader("Mcp-Session-Id", "NEW");
            res.getWriter().write("{}");
        });

        then(log.get(1)).isEqualTo("RPC -> POST /mcp status=200 session=NEW {}");
    }

    @Test
    void every_sse_event_is_an_entry() throws Exception {
        MockHttpServletResponse response = run(post("/mcp", "{}"), (req, res) -> {
            res.setContentType("text/event-stream");
            res.getOutputStream().write("id: 1\ndata: {\"a\":1}\n\n".getBytes());
            res.flushBuffer();
            res.getOutputStream().write("id: 2\ndata: {\"b\":2}\n\n".getBytes());
        });

        then(response.getContentAsString()).isEqualTo("id: 1\ndata: {\"a\":1}\n\nid: 2\ndata: {\"b\":2}\n\n");
        then(log).hasSize(3);
        then(log.get(1)).isEqualTo("RPC -> POST /mcp status=200 session=null id: 1\\ndata: {\"a\":1}");
        then(log.get(2)).isEqualTo("RPC -> POST /mcp status=200 session=null id: 2\\ndata: {\"b\":2}");
    }

    @Test
    void a_response_with_no_body_and_a_refusal_are_logged() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/mcp");
        request.addHeader("Mcp-Session-Id", "GONE");

        run(request, (req, res) -> res.setStatus(404));

        then(log).containsExactly("RPC <- DELETE /mcp session=GONE ", "RPC -> DELETE /mcp status=404 session=GONE ");
    }

    @Test
    void the_registration_endpoint_is_logged() throws Exception {
        run(post("/uzzo/register", "{\"name\":\"a\"}"), (req, res) -> res.getWriter().write("{\"ok\":true}"));

        then(log).hasSize(2);
        then(log.get(0)).endsWith("{\"name\":\"a\"}");
    }

    @Test
    void line_breaks_are_escaped_and_nothing_is_cut() throws Exception {
        String big = "x".repeat(100_000);

        run(post("/mcp", "a\nb\r\u0001" + big), (req, res) -> { });

        then(log.get(0)).doesNotContain("\n").doesNotContain("\r").endsWith("a\\nb\\r\\u0001" + big);
    }

    @Test
    void other_paths_are_not_logged() throws Exception {
        run(post("/other", "{}"), (req, res) -> { });

        then(log).isEmpty();
    }

    @Test
    void nothing_is_logged_unless_the_logger_is_at_debug() throws Exception {
        logger.setLevel(Level.INFO);

        MockHttpServletResponse response = run(post("/mcp", "{}"), (req, res) -> res.getWriter().write("ok"));

        then(log).isEmpty();
        then(response.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void a_failure_of_the_log_does_not_fail_the_request() throws Exception {
        Handler broken = new Handler() {
            @Override public void publish(LogRecord record) { throw new IllegalStateException("log is broken"); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        logger.addHandler(broken);

        MockHttpServletResponse response;
        try {
            response = run(post("/mcp", "{}"), (req, res) -> res.getWriter().write("ok"));
        } finally {
            logger.removeHandler(broken);
        }

        then(response.getContentAsString()).isEqualTo("ok");
    }

    private MockHttpServletResponse run(MockHttpServletRequest request, Application application) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> application.serve((jakarta.servlet.http.HttpServletRequest) req,
            (jakarta.servlet.http.HttpServletResponse) res));
        return response;
    }

    @FunctionalInterface
    private interface Application {
        void serve(jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException;
    }

    private static MockHttpServletRequest post(String path, String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setContent(body.getBytes());
        return request;
    }
}
