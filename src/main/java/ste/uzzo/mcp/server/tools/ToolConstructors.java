package ste.uzzo.mcp.server.tools;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;

import ste.lazyjava.dotenv.DotEnv;

/**
 * The constructors a tool class may have (tools/US-000029): none, a {@link DotEnv}, a {@link Path}
 * (the base directory), or both in either order. Nothing else can be given by the server.
 */
final class ToolConstructors {

    private ToolConstructors() {
    }

    /** The constructor to use: the one that takes the most of what the server can give. */
    static Constructor<?> choose(Class<?> type) throws NoSuchMethodException {
        if (Modifier.isAbstract(type.getModifiers()) || type.isInterface()) {
            throw new NoSuchMethodException(type.getName() + " cannot be instantiated");
        }
        return Arrays.stream(type.getDeclaredConstructors())
            .filter(ToolConstructors::supported)
            .max(Comparator.comparingInt(Constructor::getParameterCount))
            .orElseThrow(() -> new NoSuchMethodException(type.getName()
                + " needs a constructor with no parameter, a DotEnv, a Path (the base directory), or both"));
    }

    /** The arguments of the constructor: the DotEnv of the server and the base directory, null if there is none. */
    static Object[] arguments(Constructor<?> constructor, DotEnv dotEnv, Path baseDirectory) {
        Class<?>[] types = constructor.getParameterTypes();
        Object[] arguments = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            arguments[i] = types[i] == DotEnv.class ? dotEnv : baseDirectory;
        }
        return arguments;
    }

    private static boolean supported(Constructor<?> constructor) {
        Class<?>[] types = constructor.getParameterTypes();
        return types.length <= 2
            && Arrays.stream(types).allMatch(type -> type == DotEnv.class || type == Path.class)
            && Arrays.stream(types).distinct().count() == types.length;
    }
}
