package ste.uzzo.mcp.server.sandbox;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.BDDAssertions.then;

/** An HTTP DELETE on the MCP endpoint ends the session of the server (sandbox/US-000023). */
class SessionEndFilterTest {

    private final MutableClock clock = new MutableClock("2026-12-03T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final SessionEndFilter filter = new SessionEndFilter(sessions, "/mcp");

    @Test
    void delete_ends_the_session() throws Exception {
        sessions.touch("S1");

        filter(request("DELETE", "/mcp", "S1"));

        then(sessions.isActive("S1")).isFalse();
    }

    @Test
    void delete_ends_only_that_session() throws Exception {
        sessions.touch("S1");
        sessions.touch("S2");

        filter(request("DELETE", "/mcp", "S1"));

        then(sessions.isActive("S2")).isTrue();
    }

    @Test
    void a_request_the_server_accepts_makes_the_session_known() throws Exception {
        filter(request("POST", "/mcp", "S9"));

        then(sessions.isActive("S9")).isTrue();
    }

    @Test
    void the_request_that_opens_a_session_makes_it_known() throws Exception {
        MockHttpServletRequest open = request("POST", "/mcp", null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(open, response, (req, res) -> ((MockHttpServletResponse) res).setHeader("Mcp-Session-Id", "S10"));

        then(sessions.isActive("S10")).isTrue();
    }

    @Test
    void a_refused_request_does_not_make_a_session_known() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/mcp", "S11"), response, (req, res) -> ((MockHttpServletResponse) res).setStatus(404));

        then(sessions.isActive("S11")).isFalse();
    }

    @Test
    void other_requests_do_not_end_the_session() throws Exception {
        sessions.touch("S1");

        filter(request("POST", "/mcp", "S1"));
        filter(request("GET", "/mcp", "S1"));
        filter(request("DELETE", "/other", "S1"));

        then(sessions.isActive("S1")).isTrue();
    }

    @Test
    void delete_with_no_session_header_does_nothing() throws Exception {
        sessions.touch("S1");

        filter(request("DELETE", "/mcp", null));

        then(sessions.isActive("S1")).isTrue();
    }

    private void filter(MockHttpServletRequest request) throws Exception {
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
    }

    private static MockHttpServletRequest request(String method, String path, String session) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        if (session != null) {
            request.addHeader("Mcp-Session-Id", session);
        }
        return request;
    }
}
