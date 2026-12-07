package ste.uzzo.mcp.client;

import java.time.Instant;
import java.util.List;

/** What the person decided on the grants of a registered agent (discovery/US-000031). */
public record RegistrationResult(String agentId, List<GrantOutcome> grants) {

    public RegistrationResult {
        grants = List.copyOf(grants);
    }

    /**
     * The outcome of one grant: accepted for {@code lifetime} ({@code ASK}, {@code SESSION} or
     * {@code DURATION}, the last one until {@code expiresAt}), or denied (no lifetime, no expiry).
     */
    public record GrantOutcome(String grant, boolean accepted, String lifetime, Instant expiresAt) {
    }
}
