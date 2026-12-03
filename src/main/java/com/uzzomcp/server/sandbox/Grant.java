package com.uzzomcp.server.sandbox;

import java.time.Instant;

/**
 * A resource an agent has been given access to, in one session, for a limited time.
 * <p>
 * The resource is described by a string (for example {@code fs:ro:/home/ste/projects});
 * what it means is up to the stories that check it. A grant is created by {@link GrantStore}.
 */
public final class Grant {

    private final String sessionId;
    private final String resource;
    private final Lifetime lifetime;
    private final Instant expiresAt; // DURATION only
    private CallContext boundCall; // CALL only: the first call that used the grant

    Grant(String sessionId, String resource, Lifetime lifetime, Instant expiresAt) {
        this.sessionId = sessionId;
        this.resource = resource;
        this.lifetime = lifetime;
        this.expiresAt = expiresAt;
    }

    public String sessionId() {
        return sessionId;
    }

    public String resource() {
        return resource;
    }

    public Lifetime lifetime() {
        return lifetime;
    }

    /** When a DURATION grant ends; null for the other lifetimes. */
    public Instant expiresAt() {
        return expiresAt;
    }

    CallContext boundCall() {
        return boundCall;
    }

    void bindTo(CallContext call) {
        this.boundCall = call;
    }
}
