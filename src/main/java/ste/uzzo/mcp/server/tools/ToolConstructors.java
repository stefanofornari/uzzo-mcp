package ste.uzzo.mcp.server.tools;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Set;

import org.apache.lucene.index.IndexWriter;

import ste.lazyjava.dotenv.DotEnv;
import ste.uzzo.kb.indexer.embedding.EmbeddingGenerator;
import ste.uzzo.kb.indexer.pipeline.RepositoryIndexer;
import ste.uzzo.mcp.server.indexer.ProjectIndexes;
import ste.lloop.Loop;

/**
 * The constructors a tool class may have (tools/US-000029): none, a {@link DotEnv}, a {@link Path}
 * (the base directory), or both in either order. A tool of the indexer may also take the
 * {@link RepositoryIndexer}, the {@link IndexWriter} and the {@link EmbeddingGenerator} of the index of
 * the project of its session (indexer/US-000048). Nothing else can be given by the server.
 */
final class ToolConstructors {

    private static final Set<Class<?>> INDEX_TYPES = Set.of(RepositoryIndexer.class, IndexWriter.class, EmbeddingGenerator.class);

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
                + " needs a constructor with no parameter, a DotEnv, a Path (the base directory), or both"
                + " (and, for the indexer tools, the indexer, writer and embeddings of the project)"));
    }

    /** Does the constructor ask for something that comes from the index of the project? */
    static boolean needsIndex(Constructor<?> constructor) {
        return Arrays.stream(constructor.getParameterTypes()).anyMatch(INDEX_TYPES::contains);
    }

    /**
     * The arguments of the constructor: the DotEnv of the server and the base directory, null if there is none,
     * and the parts of the index of the project (null when the constructor does not ask for them).
     */
    static Object[] arguments(Constructor<?> constructor, DotEnv dotEnv, Path baseDirectory, ProjectIndexes.Project project,
            EmbeddingGenerator embeddings) {
        Class<?>[] types = constructor.getParameterTypes();
        Object[] arguments = new Object[types.length];
        Loop.on(types).loop((i, type) -> arguments[i] = type == DotEnv.class ? dotEnv
            : type == RepositoryIndexer.class ? project.indexer()
            : type == IndexWriter.class ? project.writer()
            : type == EmbeddingGenerator.class ? embeddings
            : baseDirectory);
        return arguments;
    }

    private static boolean supported(Constructor<?> constructor) {
        Class<?>[] types = constructor.getParameterTypes();
        return types.length <= 4
            && Arrays.stream(types).allMatch(type -> type == DotEnv.class || type == Path.class || INDEX_TYPES.contains(type))
            && Arrays.stream(types).distinct().count() == types.length;
    }
}
