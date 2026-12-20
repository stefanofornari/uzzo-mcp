package ste.uzzo.mcp.server.sandbox;

import java.time.Duration;
import java.util.Optional;

/**
 * Asks the person whether a tool call may use a grant whose lifetime is {@link Lifetime#ASK}
 * (sandbox/US-000034). It is called on the thread of the tool, which waits for the answer; the
 * answer is remembered by the sandbox until the call ends.
 */
public interface ToolAccessApprover {

    /** @return true if the person allows the call to use the grant; false for deny or when no one can be asked */
    boolean allow(CallContext call, String resource);

    /** What the person chose to replace an expired grant: the lifetime, and the duration for DURATION. */
    record Renewal(Lifetime lifetime, Duration duration) {
    }

    /**
     * Asks whether the call may use a timed grant whose time is over, and for how long to renew it
     * (sandbox/US-000046). Called on the thread of the tool like {@link #allow}.
     *
     * @return the new lifetime, or empty to deny; without a way to ask, nothing is renewed
     */
    default Optional<Renewal> renew(CallContext call, String resource) {
        return Optional.empty();
    }
}
