package com.uzzomcp.server.sandbox;

import java.net.URL;
import java.net.URLClassLoader;

/**
 * The class loader of a tool jar from the tools directory.
 * <p>
 * Its type is how the {@link SandboxSecurityManager} tells tool code from server code:
 * every class defined by a loader of this type, whatever its package, is restricted
 * whenever it is on the call stack. Server, Spring and JDK classes are never loaded by it.
 */
public final class ToolClassLoader extends URLClassLoader {

    /**
     * @param jar    the tool jar
     * @param parent the server's class loader, from which the tool resolves the annotations and JDK classes
     */
    public ToolClassLoader(URL jar, ClassLoader parent) {
        super(new URL[] {jar}, parent);
    }
}
