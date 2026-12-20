package ste.uzzo.mcp.server.rpc;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Logs the RPC traffic on the wire (server/US-000045): every message received and sent on the
 * MCP endpoint and on the registration endpoint, as it is, to the logger
 * {@code ste.uzzo.mcp.server.rpc} at DEBUG. Off by default; when the logger is not at DEBUG the
 * request goes through untouched and nothing is buffered. Nothing is truncated or masked: the
 * log can hold file contents and secrets. A failure of the log never fails the request.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public final class RpcLogFilter extends OncePerRequestFilter implements WireText {

    /** The name of the logger, to be set to DEBUG to log the traffic. */
    public static final String LOGGER = "ste.uzzo.mcp.server.rpc";

    static final String REGISTRATION_PATH = "/uzzo/register";
    private static final String SESSION_HEADER = "Mcp-Session-Id";
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(LOGGER);

    // outside the hierarchy of the wire log, which is off by default and may be what is failing
    private static final org.slf4j.Logger FAILURE = org.slf4j.LoggerFactory.getLogger("ste.uzzo.mcp.server.RpcLogFilter");

    private final String endpoint;

    RpcLogFilter(@Value("${spring.ai.mcp.server.streamable-http.mcp-endpoint:/mcp}") String endpoint) {
        this.endpoint = endpoint;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !LOG.isDebugEnabled() || !(endpoint.equals(path) || REGISTRATION_PATH.equals(path));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ReplayableRequest replay = new ReplayableRequest(request, request.getInputStream().readAllBytes());
        String requestSession = request.getHeader(SESSION_HEADER);
        safely(() -> LOG.debug("RPC <- {} {} session={} {}", request.getMethod(), request.getRequestURI(),
            requestSession, escape(replay.text())));

        TeeResponse tee = new TeeResponse(response, (sent, body) -> safely(() -> {
            String session = sent.getHeader(SESSION_HEADER);
            LOG.debug("RPC -> {} {} status={} session={} {}", request.getMethod(), request.getRequestURI(),
                sent.getStatus(), session != null ? session : requestSession, escape(body));
        }));
        try {
            chain.doFilter(replay, tee);
        } finally {
            if (request.isAsyncStarted()) {
                request.getAsyncContext().addListener(tee);
            } else {
                tee.emit(true);
            }
        }
    }

    private void safely(Runnable log) {
        try {
            log.run();
        } catch (RuntimeException e) {
            FAILURE.warn("Cannot log the RPC traffic: {}", e.toString());
        }
    }
}
