package ste.uzzo.mcp.server.sandbox;

import java.io.File;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Which executables are the Maven of a session (sandbox/US-000054): {@code mvnw} in the base directory of
 * the session's agent, or {@code mvn} in a directory of the server's {@code PATH}. Paths are compared as
 * the JDK checks them, absolute and normalized, so {@code ..} cannot climb out of the base directory.
 *
 * @param path          the value of the {@code PATH} the server finds {@code mvn} in
 * @param baseDirectory the base directory of the agent registered in a session, by session id
 */
public record MavenExecutables(Supplier<String> path, Function<String, Optional<Path>> baseDirectory) {

    /** The wrapper of a project. */
    public static final String WRAPPER = "mvnw";

    /** Maven on the {@code PATH}. */
    public static final String MAVEN = "mvn";

    /** The executables of the server: {@code PATH} from the environment of the server. */
    public static MavenExecutables of(Function<String, Optional<Path>> baseDirectory) {
        return new MavenExecutables(() -> System.getenv("PATH"), baseDirectory);
    }

    /** Is the file the Maven that the session may start? */
    boolean isMaven(String sessionId, Path file) {
        Path target = file.toAbsolutePath().normalize();
        Path name = target.getFileName();
        Path parent = target.getParent();
        if (name == null || parent == null) {
            return false;
        }
        if (WRAPPER.equals(name.toString())) {
            return baseDirectory.apply(sessionId).map(base -> base.toAbsolutePath().normalize().equals(parent)).orElse(false);
        }
        return MAVEN.equals(name.toString()) && onThePath(parent);
    }

    private boolean onThePath(Path directory) {
        String value = path.get();
        if (value == null) {
            return false;
        }
        // a plain loop: this runs inside the permission checks of the security manager
        for (String entry : value.split(File.pathSeparator)) {
            if (!entry.isBlank() && Path.of(entry).toAbsolutePath().normalize().equals(directory)) {
                return true;
            }
        }
        return false;
    }
}
