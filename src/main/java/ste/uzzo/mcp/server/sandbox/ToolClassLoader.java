package ste.uzzo.mcp.server.sandbox;

import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The class loader of a tool jar from the tools directory.
 * <p>
 * Its type is how the {@link SandboxSecurityManager} tells tool code from server code:
 * every class defined by a loader of this type, whatever its package, is restricted
 * whenever it is on the call stack. Server, Spring and JDK classes are never loaded by it.
 */
public final class ToolClassLoader extends URLClassLoader {

    private static final Set<Path> TOOL_JARS = ConcurrentHashMap.newKeySet();

    /**
     * @param jar    the tool jar
     * @param parent the server's class loader, from which the tool resolves the annotations and JDK classes
     */
    public ToolClassLoader(URL jar, ClassLoader parent) {
        super(new URL[] {jar}, parent);
        try {
            TOOL_JARS.add(Path.of(jar.toURI()).toAbsolutePath().normalize());
        } catch (URISyntaxException | RuntimeException e) {
            // not a file: the jar is then not among the files a tool may cause to be read
        }
    }

    /** Is the file a tool jar that a loader of this type was made for? Its classes are read from it. */
    static boolean isToolJar(Path file) {
        return TOOL_JARS.contains(file);
    }
}
