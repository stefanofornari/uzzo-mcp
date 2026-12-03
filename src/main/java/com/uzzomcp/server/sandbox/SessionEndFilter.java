package com.uzzomcp.server.sandbox;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ends the session in the {@link SessionRegistry} when the client deletes it: an HTTP
 * {@code DELETE} on the MCP endpoint with the {@code Mcp-Session-Id} header (sandbox/US-000023).
 * Spring AI MCP gives no callback for it. The session ends whatever the answer of the
 * server, so grants never outlive a delete the client has sent.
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
        return !"DELETE".equals(request.getMethod()) || !endpoint.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } finally {
            sessions.end(request.getHeader(SESSION_HEADER));
        }
    }
}
