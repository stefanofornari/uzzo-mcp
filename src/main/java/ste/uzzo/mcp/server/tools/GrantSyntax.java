package ste.uzzo.mcp.server.tools;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Set;

/**
 * The grants a registration may ask for: {@code fs:r|rw:<absolute directory>},
 * {@code http|https:r|w|rw:/}, {@code userinfo:r:/} and {@code process:e:mvn} (tools/US-000026,
 * sandbox/US-000044, server/US-000053).
 */
final class GrantSyntax {

    private static final Set<String> INTERNET_MODES = Set.of("r", "w", "rw");

    private GrantSyntax() {
    }

    /** Why the grant is not valid, naming it; null when it is. */
    static String problem(String grant) {
        if (grant == null || grant.isBlank()) {
            return "Invalid grant '" + grant + "': it is empty";
        }
        String[] parts = grant.split(":", 3);
        if (parts.length != 3) {
            return "Invalid grant '" + grant + "': expected resource:mode:target";
        }
        switch (parts[0]) {
            case "fs":
                if (!parts[1].equals("r") && !parts[1].equals("rw")) {
                    return "Invalid grant '" + grant + "': the mode of a directory is r or rw";
                }
                try {
                    if (!Path.of(parts[2]).isAbsolute()) {
                        return "Invalid grant '" + grant + "': the directory must be an absolute path";
                    }
                } catch (InvalidPathException e) {
                    return "Invalid grant '" + grant + "': the directory is not a valid path";
                }
                return null;
            case "http", "https":
                if (!INTERNET_MODES.contains(parts[1])) {
                    return "Invalid grant '" + grant + "': the mode of an internet grant is r, w or rw";
                }
                if (!parts[2].equals("/")) {
                    return "Invalid grant '" + grant + "': only the target / (any host) is supported for now";
                }
                return null;
            case "userinfo":
                if (!parts[1].equals("r")) {
                    return "Invalid grant '" + grant + "': the mode of userinfo is r";
                }
                if (!parts[2].equals("/")) {
                    return "Invalid grant '" + grant + "': only the target / is supported for userinfo";
                }
                return null;
            case "process":
                if (!parts[1].equals("e")) {
                    return "Invalid grant '" + grant + "': the mode of process is e";
                }
                if (!parts[2].equals("mvn")) {
                    return "Invalid grant '" + grant + "': only the target mvn is supported for process";
                }
                return null;
            default:
                return "Invalid grant '" + grant + "': unsupported resource '" + parts[0]
                    + "', use fs, http, https, userinfo or process";
        }
    }
}
