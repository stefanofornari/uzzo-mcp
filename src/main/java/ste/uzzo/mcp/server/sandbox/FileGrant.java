package ste.uzzo.mcp.server.sandbox;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * A directory grant, {@code fs:ro:<directory>} or {@code fs:rw:<directory>} (sandbox/US-000024).
 * <p>
 * {@code ro} allows reading and listing, {@code rw} also writing and deleting; both cover
 * everything under the directory, and executing is never allowed. Paths are compared in their
 * canonical form, so {@code ..} and links that lead outside the directory do not match.
 */
record FileGrant(Mode mode, Path directory) {

    enum Mode { RO, RW }

    enum Access { READ, WRITE }

    private static final String PREFIX = "fs:";

    /** The directory grant a resource describes; empty when it is not one or is malformed. */
    static Optional<FileGrant> parse(String resource) {
        if (resource == null || !resource.startsWith(PREFIX)) {
            return Optional.empty();
        }
        String rest = resource.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        if (colon < 0) {
            return Optional.empty();
        }
        Mode mode = switch (rest.substring(0, colon)) {
            case "ro" -> Mode.RO;
            case "rw" -> Mode.RW;
            default -> null;
        };
        String directory = rest.substring(colon + 1);
        if (mode == null || directory.isBlank()) {
            return Optional.empty();
        }
        try {
            return canonical(Path.of(directory)).map(dir -> new FileGrant(mode, dir));
        } catch (RuntimeException e) { // an invalid path
            return Optional.empty();
        }
    }

    /** Is the canonical path inside the directory and is the access covered by the mode? */
    boolean allows(Path canonicalPath, Access access) {
        return canonicalPath.startsWith(directory) && (access == Access.READ || mode == Mode.RW);
    }

    /**
     * The path with every link resolved. For a path that does not exist yet, the closest
     * existing parent is resolved and the missing names are put back; a missing part that
     * climbs up ({@code ..}) cannot be resolved, so it gives no path and nothing matches.
     */
    static Optional<Path> canonical(Path path) {
        Path absolute = path.toAbsolutePath();
        Deque<Path> missing = new ArrayDeque<>();
        Path existing = absolute;
        while (existing != null) {
            try {
                Path resolved = existing.toRealPath();
                for (Path name : missing) {
                    if (name.toString().equals("..")) {
                        return Optional.empty();
                    }
                    resolved = resolved.resolve(name);
                }
                return Optional.of(resolved.normalize());
            } catch (NoSuchFileException e) {
                missing.addFirst(existing.getFileName());
                existing = existing.getParent();
            } catch (IOException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }
}
