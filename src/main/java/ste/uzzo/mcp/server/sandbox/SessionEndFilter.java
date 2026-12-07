package ste.uzzo.mcp.server.sandbox;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps the {@link SessionRegistry} in step with the MCP sessions of the server.
 * <p>
 * An HTTP {@code DELETE} on the MCP endpoint with the {@code Mcp-Session-Id} header ends the
 * session (sandbox/US-000023); Spring AI MCP gives no callback for it, and the session ends
 * whatever the answer of the server, so grants never outlive a delete the client has sent.
 * Any other request the server accepts on the endpoint, the one that opens the session
 * included, makes the session known and active (transport/US-000030), so that a session
 * that has not called a tool yet can register its agent.
 */
final class SessionEndFilter extends OncePerRequestFilter {

    static final String SESSION_HEADER = "Mcp-Session-Id";

    private final SessionRegistry sessions;
    private final String endpoint;

    SessionEndFilter(SessionRegistry sessions, String endpoint) {
        this.sessions = sessions;
        this.endpoint = endpoint;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !endpoint.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ("DELETE".equals(request.getMethod())) {
            try {
                chain.doFilter(request, response);
            } finally {
                sessions.end(request.getHeader(SESSION_HEADER));
            }
            return;
        }
        chain.doFilter(request, response);
        if (response.getStatus() < 400) { // an unknown session is refused by the server: it stays unknown
            String id = request.getHeader(SESSION_HEADER);
            sessions.touch(id != null ? id : response.getHeader(SESSION_HEADER));
        }
    }
}
