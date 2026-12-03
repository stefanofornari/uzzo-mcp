package com.uzzomcp.server.sandbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The MCP sessions the server knows, by session id (main scope, "Session management and
 * life cycle").
 * <p>
 * Spring AI MCP does not tell the server when a session ends, so the server ends a session
 * itself: when the client deletes it ({@link SessionEndFilter}) or when no call used it for
 * the idle timeout. A session is {@linkplain #touch touched} by every tool call and by
 * every grant accepted for it. A session id the registry does not know is not active, for
 * example after a restart: it has no agent and no grants. Expired sessions are ended when
 * the registry is used, so no thread is needed.
 */
public final class SessionRegistry {

    /** Used when nothing else is configured: {@code uzzo.sessions.idle-timeout}. */
    public static final Duration DEFAULT_IDLE_TIMEOUT = Duration.ofMinutes(30);

    private final Clock clock;
    private final Duration idleTimeout;
    private final Map<String, Instant> lastUsed = new ConcurrentHashMap<>();
    private final List<Consumer<String>> endListeners = new CopyOnWriteArrayList<>();

    public SessionRegistry(Clock clock, Duration idleTimeout) {
        if (idleTimeout == null || idleTimeout.isZero() || idleTimeout.isNegative()) {
            throw new IllegalArgumentException("The idle timeout must be positive: " + idleTimeout);
        }
        this.clock = clock;
        this.idleTimeout = idleTimeout;
    }

    /** Marks the session as used now; a null id (a call outside a session) is ignored. */
    public void touch(String sessionId) {
        if (sessionId == null) {
            return;
        }
        sweep();
        lastUsed.put(sessionId, clock.instant());
    }

    /** True while the session is known and has not been idle for the idle timeout. */
    public boolean isActive(String sessionId) {
        if (sessionId == null) {
            return false;
        }
        Instant used = lastUsed.get(sessionId);
        if (used == null) {
            return false;
        }
        if (isIdle(used)) {
            end(sessionId);
            return false;
        }
        return true;
    }

    /** Ends the session now; its listeners are told once. Ending an unknown session does nothing. */
    public void end(String sessionId) {
        if (sessionId != null && lastUsed.remove(sessionId) != null) {
            for (Consumer<String> listener : endListeners) {
                listener.accept(sessionId);
            }
        }
    }

    /** Ends every session that has been idle for the idle timeout. */
    public void sweep() {
        lastUsed.forEach((id, used) -> {
            if (isIdle(used)) {
                end(id);
            }
        });
    }

    /** Called with the id of every session that ends, however it ends. */
    public void onEnd(Consumer<String> listener) {
        endListeners.add(listener);
    }

    private boolean isIdle(Instant used) {
        return !clock.instant().isBefore(used.plus(idleTimeout));
    }
}
