package ste.uzzo.mcp.server.sandbox;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The MCP sessions the server knows, by session id (main scope, "Session management and
 * life cycle").
 * <p>
 * Spring AI MCP does not tell the server when a session ends, so the server ends a session
 * itself: when the client deletes it ({@link SessionEndFilter}) or when no call used it for
 * the idle timeout. A session is {@linkplain #touch touched} by every tool call and by
 * every grant accepted for it. A session id the registry does not know is not active, for
 * example after a restart: it has no agent and no grants. Expired sessions are ended when
 * the registry is used, so no thread is needed. A session's temporary directory is created
 * when a tool first needs it and removed when the session ends.
 */
public final class SessionRegistry implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(SessionRegistry.class);

    /** Used when nothing else is configured: {@code uzzo.sessions.idle-timeout}. */
    public static final Duration DEFAULT_IDLE_TIMEOUT = Duration.ofMinutes(30);

    private final Clock clock;
    private final Duration idleTimeout;
    private final Map<String, Instant> lastUsed = new ConcurrentHashMap<>();
    private final Map<String, Path> temporaryDirectories = new ConcurrentHashMap<>();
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
            removeTemporaryDirectory(sessionId);
            for (Consumer<String> listener : endListeners) {
                listener.accept(sessionId);
            }
        }
    }

    /** Ends all known sessions and removes their temporary directories during server shutdown. */
    @Override
    public void close() {
        List.copyOf(lastUsed.keySet()).forEach(this::end);
        List.copyOf(temporaryDirectories.keySet()).forEach(this::removeTemporaryDirectory);
    }

    /** Creates the session's temporary directory on first use. */
    public Optional<Path> temporaryDirectory(String sessionId) throws IOException {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        if (!isActive(sessionId)) {
            return Optional.empty();
        }
        Path directory = temporaryDirectories.get(sessionId);
        if (directory != null) {
            return Optional.of(directory);
        }
        synchronized (temporaryDirectories) {
            if (!isActive(sessionId)) {
                return Optional.empty();
            }
            directory = temporaryDirectories.get(sessionId);
            if (directory == null) {
                directory = Files.createTempDirectory("uzzo-session-").toRealPath();
                temporaryDirectories.put(sessionId, directory);
            }
            return Optional.of(directory);
        }
    }

    /** The temporary directory of a session, if it has been created and not ended. */
    Optional<Path> temporaryDirectoryIfPresent(String sessionId) {
        if (sessionId == null || sessionId.isBlank() || !isActive(sessionId)) {
            return Optional.empty();
        }
        return Optional.ofNullable(temporaryDirectories.get(sessionId));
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

    private void removeTemporaryDirectory(String sessionId) {
        Path directory;
        synchronized (temporaryDirectories) {
            directory = temporaryDirectories.remove(sessionId);
        }
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try {
            Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                    if (error != null) {
                        throw error;
                    }
                    Files.delete(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOG.error("Cannot remove temporary directory {} for session {}: {}", directory, sessionId, e.toString());
        }
    }

    private boolean isIdle(Instant used) {
        return !clock.instant().isBefore(used.plus(idleTimeout));
    }
}
