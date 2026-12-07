package ste.uzzo.mcp.server.sandbox;

import java.util.Optional;
import java.util.Set;

/**
 * An internet grant, {@code http:<mode>:/} or {@code https:<mode>:/} (sandbox/US-000025).
 * <p>
 * The sandbox sees sockets, not URLs: an {@code http} grant allows connecting to port 80 and an
 * {@code https} grant to port 443, of any host, and resolving names. The mode ({@code r},
 * {@code w} or {@code rw}) is accepted and not enforced. Listening and accepting are never
 * allowed.
 */
enum InternetGrant {

    HTTP("http", 80),
    HTTPS("https", 443);

    private static final Set<String> MODES = Set.of("r", "w", "rw");

    private final String scheme;
    private final int port;

    InternetGrant(String scheme, int port) {
        this.scheme = scheme;
        this.port = port;
    }

    int port() {
        return port;
    }

    String scheme() {
        return scheme;
    }

    /** The internet grant a resource describes; empty when it is not one or is malformed. */
    static Optional<InternetGrant> parse(String resource) {
        if (resource == null) {
            return Optional.empty();
        }
        String[] parts = resource.split(":", 3);
        if (parts.length != 3 || !MODES.contains(parts[1]) || !parts[2].startsWith("/")) {
            return Optional.empty();
        }
        for (InternetGrant grant : values()) {
            if (grant.scheme.equals(parts[0])) {
                return Optional.of(grant);
            }
        }
        return Optional.empty();
    }

    /** The grant for a scheme or a port, if there is one. */
    static Optional<InternetGrant> forPort(int port) {
        for (InternetGrant grant : values()) {
            if (grant.port == port) {
                return Optional.of(grant);
            }
        }
        return Optional.empty();
    }

    static Optional<InternetGrant> forScheme(String scheme) {
        for (InternetGrant grant : values()) {
            if (grant.scheme.equalsIgnoreCase(scheme)) {
                return Optional.of(grant);
            }
        }
        return Optional.empty();
    }
}
