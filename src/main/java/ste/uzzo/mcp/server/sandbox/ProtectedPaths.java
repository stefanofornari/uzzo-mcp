package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Path;

/**
 * What no grant opens to a tool (sandbox/US-000038): the server's installation folder, and the
 * tools directory and what contains it, which a tool can never change.
 * <p>
 * Paths are compared in their canonical form, as for directory grants, so {@code ..} and links
 * do not get round the rule. Until the server publishes the folders nothing is protected beyond
 * what grants already deny.
 */
final class ProtectedPaths {

    private record Folders(Path installation, Path tools) {
    }

    private static volatile Folders folders;

    private ProtectedPaths() {
    }

    /**
     * @param installation the working directory of the server at startup
     * @param tools        the tools directory, wherever it is
     */
    static void use(Path installation, Path tools) {
        folders = new Folders(
            FileGrant.canonical(installation).orElseThrow(),
            FileGrant.canonical(tools).orElseThrow());
    }

    /** Loads what a check needs, before the manager is installed. */
    static void preload() {
        denies(Path.of("."), FileGrant.Access.WRITE);
        new Folders(null, null);
    }

    static void clear() {
        folders = null;
    }

    /**
     * Is the access to the canonical path denied whatever the grants say? Nothing of the installation
     * folder is accessible; the tools directory and the directories that contain it or the
     * installation folder cannot be written, deleted or renamed. Reading class and jar files for class loading
     * is decided before this is asked.
     */
    static boolean denies(Path target, FileGrant.Access access) {
        Folders current = folders;
        if (current == null) {
            return false;
        }
        if (target.startsWith(current.installation())) {
            return true;
        }
        if (access == FileGrant.Access.READ) {
            return false;
        }
        Path tools = current.tools();
        return target.startsWith(tools) || tools.startsWith(target) || current.installation().startsWith(target);
    }
}
