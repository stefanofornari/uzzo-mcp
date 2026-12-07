package ste.uzzo.mcp.server.approval;

import java.time.Duration;

import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.Lifetime;

/**
 * The answer to a request: denied, or granted as a whole with a limited lifetime
 * (server/US-000027). There is no way to grant without a limit.
 *
 * @param granted  whether the request was granted
 * @param lifetime for how long, when granted
 * @param duration for a DURATION lifetime: more than zero, at most 24 hours
 */
public record Decision(boolean granted, Lifetime lifetime, Duration duration) {

    public Decision {
        if (granted) {
            if (lifetime == null) {
                throw new IllegalArgumentException("A granted request needs a lifetime");
            }
            if (lifetime == Lifetime.DURATION
                && (duration == null || duration.isZero() || duration.isNegative() || duration.compareTo(GrantStore.MAX_DURATION) > 0)) {
                throw new IllegalArgumentException("The duration is more than zero and at most 24 hours: " + duration);
            }
        }
    }

    public static Decision denied() {
        return new Decision(false, null, null);
    }

    public static Decision granted(Lifetime lifetime) {
        return new Decision(true, lifetime, null);
    }

    public static Decision grantedFor(Duration duration) {
        return new Decision(true, Lifetime.DURATION, duration);
    }
}
