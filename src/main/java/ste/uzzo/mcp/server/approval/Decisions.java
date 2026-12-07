package ste.uzzo.mcp.server.approval;

import java.util.List;

/**
 * The answer to a request: one {@link Decision} for each requested grant, in the order of the
 * request (server/US-000033).
 */
public record Decisions(List<Decision> grants) {

    public Decisions {
        grants = List.copyOf(grants);
    }

    /** Every grant of the request denied. */
    public static Decisions denied(GrantRequest request) {
        return all(request, Decision.denied());
    }

    /** The same decision for every grant of the request. */
    public static Decisions all(GrantRequest request, Decision decision) {
        return new Decisions(request.grants().stream().map(grant -> decision).toList());
    }

    /** The decision for the grant at {@code index}; a grant the answer does not cover is denied. */
    public Decision get(int index) {
        return index < grants.size() ? grants.get(index) : Decision.denied();
    }
}
