package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The grants of the sessions, in memory only: a restart removes all of them
 * (sandbox/US-000023).
 * <p>
 * A grant belongs to one session and is found only from a call of that session. An ended
 * grant is not found, whatever the tool does, and is removed: a SESSION grant when the
 * session ends or expires. A DURATION grant whose time is over allows nothing and is not found by
 * {@link #find}, but it stays until the session ends, so that the person can be asked to renew it
 * ({@link #findExpired}, sandbox/US-000046). An ASK grant stays for the session but is never found
 * by {@link #find}: it allows nothing by itself.
 */
public final class GrantStore {

    public static final Duration DEFAULT_DURATION = Duration.ofMinutes(10);
    public static final Duration MAX_DURATION = Duration.ofHours(24);

    private final Clock clock;
    private final SessionRegistry sessions;
    private final Map<String, List<Grant>> bySession = new HashMap<>();

    public GrantStore(Clock clock, SessionRegistry sessions) {
        this.clock = clock;
        this.sessions = sessions;
        sessions.onEnd(this::removeSession);
    }

    /** Adds a grant for a session; a DURATION grant lasts {@link #DEFAULT_DURATION}. */
    public Grant add(String sessionId, String resource, Lifetime lifetime) {
        return add(sessionId, resource, lifetime, null);
    }

    /**
     * Adds a grant for a session and keeps the session alive.
     *
     * @param duration only for DURATION: more than zero and at most 24 hours; null means 10 minutes
     * @throws IllegalArgumentException when the grant would have no limit or a limit that is not allowed
     */
    public synchronized Grant add(String sessionId, String resource, Lifetime lifetime, Duration duration) {
        if (sessionId == null || sessionId.isBlank() || resource == null || resource.isBlank()) {
            throw new IllegalArgumentException("A grant needs a session and a resource");
        }
        if (lifetime == null) {
            throw new IllegalArgumentException("A grant needs a lifetime");
        }
        Duration length = null;
        if (lifetime == Lifetime.DURATION) {
            length = duration == null ? DEFAULT_DURATION : duration;
            if (length.isNegative() || length.isZero() || length.compareTo(MAX_DURATION) > 0) {
                throw new IllegalArgumentException(
                    "The duration of a grant is more than zero and at most 24 hours: " + length);
            }
        }
        sessions.touch(sessionId);
        Grant grant = new Grant(sessionId, resource, lifetime, length == null ? null : clock.instant().plus(length));
        bySession.computeIfAbsent(sessionId, id -> new ArrayList<>()).add(grant);
        return grant;
    }

    /**
     * The grant of the call's session for the resource, if there is one that has not ended.
     * An ASK grant is not found: the person has to be asked at each call.
     */
    public Optional<Grant> find(CallContext call, String resource) {
        return findMatching(call, grant -> grant.resource().equals(resource));
    }

    /**
     * Like {@link #find}, for a grant chosen by a test on the grant (for example, a directory
     * grant that covers a path). An ASK grant is not found.
     */
    public Optional<Grant> findMatching(CallContext call, Predicate<Grant> matches) {
        return lookup(call, matches, Mode.ACTIVE);
    }

    /**
     * The ASK grant of the call's session that matches, if any: the sandbox asks the person before
     * it lets the call use it (sandbox/US-000034).
     */
    public Optional<Grant> findAsking(CallContext call, Predicate<Grant> matches) {
        return lookup(call, matches, Mode.ASKING);
    }

    /**
     * The timed grant of the call's session that matches and whose time is over, if any, while the
     * session is still active: the sandbox asks the person whether to renew it (sandbox/US-000046).
     */
    public Optional<Grant> findExpired(CallContext call, Predicate<Grant> matches) {
        return lookup(call, matches, Mode.EXPIRED);
    }

    /**
     * Replaces the expired grants of the session for the resource with a new one, chosen by the person.
     * Nothing is added when the session has ended meanwhile.
     */
    public synchronized void renew(String sessionId, String resource, Lifetime lifetime, Duration duration) {
        if (!sessions.isActive(sessionId)) {
            return;
        }
        List<Grant> grants = bySession.get(sessionId);
        if (grants != null) {
            grants.removeIf(grant -> hasEnded(grant) && grant.resource().equals(resource));
        }
        add(sessionId, resource, lifetime, duration);
    }

    /** Whether a canonical path is inside the always-readable and writable directory of this call's session. */
    boolean isSessionTemporaryPath(CallContext call, Path canonicalPath) {
        return call != null && sessions.temporaryDirectoryIfPresent(call.sessionId())
            .filter(canonicalPath::startsWith)
            .isPresent();
    }

    private enum Mode { ACTIVE, ASKING, EXPIRED }

    private synchronized Optional<Grant> lookup(CallContext call, Predicate<Grant> matches, Mode mode) {
        String sessionId = call == null ? null : call.sessionId();
        if (!sessions.isActive(sessionId)) { // may end the session and so remove its grants
            return Optional.empty();
        }
        List<Grant> grants = bySession.get(sessionId);
        if (grants == null) {
            return Optional.empty();
        }
        Grant found = null;
        for (Grant grant : grants) {
            if (found == null && isCandidate(grant, mode) && matches.test(grant)) {
                found = grant;
            }
        }
        return Optional.ofNullable(found);
    }

    private boolean isCandidate(Grant grant, Mode mode) {
        boolean ended = hasEnded(grant);
        return switch (mode) {
            case ACTIVE -> !ended && grant.lifetime() != Lifetime.ASK;
            case ASKING -> grant.lifetime() == Lifetime.ASK;
            case EXPIRED -> ended;
        };
    }

    private boolean hasEnded(Grant grant) {
        return switch (grant.lifetime()) {
            case ASK, SESSION -> false; // removed when the session ends
            case DURATION -> !clock.instant().isBefore(grant.expiresAt());
        };
    }

    /** Ends every grant of the session now (a new registration replaces the previous one). */
    public synchronized void revoke(String sessionId) {
        bySession.remove(sessionId);
    }

    private void removeSession(String sessionId) {
        revoke(sessionId);
    }
}
