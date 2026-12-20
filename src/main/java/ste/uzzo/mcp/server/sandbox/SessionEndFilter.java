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

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(SessionEndFilter.class);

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
        String requested = request.getHeader(SESSION_HEADER);
        long start = System.nanoTime();
        LOG.debug("MCP request {} session={} known={}", request.getMethod(), requested,
            requested != null && sessions.isActive(requested));
        if ("DELETE".equals(request.getMethod())) {
            LOG.info("MCP session {} ended by the client with DELETE", requested);
            try {
                chain.doFilter(request, response);
            } finally {
                sessions.end(requested);
            }
            return;
        }
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            LOG.warn("MCP request {} session={} failed after {}ms: {}", request.getMethod(), requested,
                (System.nanoTime() - start) / 1_000_000, e.toString());
            throw e;
        }
        if (response.getStatus() >= 400) {
            LOG.warn("MCP request {} session={} answered with status {} after {}ms (session known={})",
                request.getMethod(), requested, response.getStatus(), (System.nanoTime() - start) / 1_000_000,
                requested != null && sessions.isActive(requested));
        }
        if (response.getStatus() < 400) { // an unknown session is refused by the server: it stays unknown
            String id = request.getHeader(SESSION_HEADER);
            sessions.touch(id != null ? id : response.getHeader(SESSION_HEADER));
        }
    }
}
