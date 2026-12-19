package ste.uzzo.mcp.server.sandbox;

import java.util.Optional;

/**
 * The user information grant, {@code userinfo:r:/} (sandbox/US-000044).
 * <p>
 * It allows {@code RuntimePermission accessUserInformation}, which the JDK checks when code looks
 * up the user and group that own a file. It gives names only: the file itself still needs its own
 * grant. The mode is {@code r} and the target is {@code /}; every other spelling is refused at
 * registration and gives no access here.
 */
final class UserInfoGrant {

    static final String RESOURCE = "userinfo:r:/";

    private static final UserInfoGrant GRANT = new UserInfoGrant();

    private UserInfoGrant() {
    }

    /** The user information grant a resource describes; empty when it is not one or is malformed. */
    static Optional<UserInfoGrant> parse(String resource) {
        return RESOURCE.equals(resource) ? Optional.of(GRANT) : Optional.empty();
    }
}
