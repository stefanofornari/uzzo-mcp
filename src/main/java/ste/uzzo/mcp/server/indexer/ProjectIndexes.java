package ste.uzzo.mcp.server.indexer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import org.apache.lucene.index.CorruptIndexException;
import org.apache.lucene.index.IndexFormatTooNewException;
import org.apache.lucene.index.IndexFormatTooOldException;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.LockObtainFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ste.uzzo.mcp.server.tools.AgentRegistration;
import ste.uzzo.kb.indexer.analysis.IndexAnalyzers;
import ste.uzzo.kb.indexer.embedding.EmbeddingGenerator;
import ste.uzzo.kb.indexer.pipeline.ExcludedPaths;
import ste.uzzo.kb.indexer.pipeline.IndexDirectories;
import ste.uzzo.kb.indexer.pipeline.IndexingListener;
import ste.uzzo.kb.indexer.pipeline.RepositoryIndexer;
import ste.uzzo.kb.indexer.pipeline.RepositoryWatcher;
import ste.uzzo.kb.indexer.similarity.IndexSimilarities;
import ste.uzzo.kb.indexer.spec.SpecSectionSplitter;
import ste.uzzo.kb.indexer.symbol.SymbolExtractor;

/**
 * The indexes of the projects the agents work on (indexer/US-000049).
 *
 * <p>A project is opened the first time an agent registers with it: its index in
 * {@value #INDEX_FOLDER} is opened (or created), brought up to date and kept up to date by a watcher,
 * all in the background. Later registrations share what is open. Nothing is closed until {@link #close()}.
 */
public final class ProjectIndexes implements AutoCloseable {

    /** The folder of the index, in the root of the project. */
    public static final String INDEX_FOLDER = ".uzz-index";

    private static final Logger LOG = LoggerFactory.getLogger(ProjectIndexes.class);

    private final Supplier<EmbeddingGenerator> loader;
    private final Duration debounce;
    private final Map<Path, Project> projects = new ConcurrentHashMap<>();
    private final ExecutorService background = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "project-index");
        thread.setDaemon(true);
        return thread;
    });
    private EmbeddingGenerator embeddings;

    /**
     * @param loader loads the embedding model; called once, in the background, for all the projects
     * @param debounce how long the watcher waits for changes to settle before a pass
     */
    public ProjectIndexes(Supplier<EmbeddingGenerator> loader, Duration debounce) {
        this.loader = loader;
        this.debounce = debounce;
    }

    /**
     * The index of the project at {@code base}, which is opened in the background if it is not yet.
     * The same project reached through links or {@code ..} is the same index. An index that failed to open
     * is tried again, as the registration of the project is the sign that its cause may have been fixed
     * (indexer/US-000050).
     */
    public Project open(Path base) {
        return projects.compute(canonical(base), (key, known) -> known != null && !known.failed() ? known : create(key));
    }

    /** The index of the project as it is now, opened if it was never: a failure is not tried again. */
    public Project current(Path base) {
        return projects.computeIfAbsent(canonical(base), this::create);
    }

    private Project create(Path root) {
        Project project = new Project(root);
        background.execute(() -> start(project));
        return project;
    }

    /** Opens the project of every agent that registers. */
    public void listenTo(AgentRegistration registration) {
        registration.onRegistered(session -> registration.agent(session).ifPresent(agent -> {
            try {
                if (Files.isDirectory(agent.baseDirectory())) {
                    open(agent.baseDirectory());
                }
            } catch (RuntimeException x) {
                LOG.warn("Cannot index the project {} of session {}: {}", agent.baseDirectory(), session, x.toString());
            }
        }));
    }

    /** The embedding model, loaded on first use and shared by all the projects. */
    public synchronized EmbeddingGenerator embeddings() {
        if (embeddings == null) {
            embeddings = loader.get();
        }
        return embeddings;
    }

    @Override
    public void close() {
        background.shutdownNow();
        projects.values().forEach(Project::close);
        projects.clear();
    }

    private static Path canonical(Path base) {
        try {
            return base.toRealPath();
        } catch (IOException x) {
            return base.toAbsolutePath().normalize();
        }
    }

    /** Why an index cannot be opened, in a line for the client. */
    private static String reasonOf(Exception failure) {
        String subject = "The index of this project ";
        if (failure instanceof LockObtainFailedException) {
            return subject + "is locked by another process (another server, or a crash left " + INDEX_FOLDER
                + "/write.lock): remove the lock by hand when nothing uses the index";
        }
        if (failure instanceof CorruptIndexException || failure instanceof IndexFormatTooOldException
                || failure instanceof IndexFormatTooNewException) {
            return subject + "is corrupt: delete the folder " + INDEX_FOLDER + " and register again";
        }
        String detail = failure.getClass().getSimpleName() + (failure.getMessage() == null ? "" : ": " + failure.getMessage());
        return subject + "cannot be created or opened (" + detail.replaceAll("\\s+", " ") + ")";
    }

    private void start(Project project) {
        try {
            project.open();
            project.opened.complete(project);
        } catch (IOException | RuntimeException x) {
            project.unavailable = reasonOf(x);
            LOG.error("Cannot open the index of {}: {}", project.root, project.unavailable, x);
            project.opened.completeExceptionally(x);
            project.scanned.completeExceptionally(x);
            return;
        }
        try {
            embeddings();
            project.watch(debounce);
            project.indexer.reindex(project.root);
            project.scanned.complete(null);
        } catch (IOException | RuntimeException x) {
            LOG.error("Cannot index {}", project.root, x);
            project.scanned.completeExceptionally(x);
        }
    }

    /** The index of one project. */
    public static final class Project {

        private final Path root;
        private final CompletableFuture<Project> opened = new CompletableFuture<>();
        private final CompletableFuture<Void> scanned = new CompletableFuture<>();
        private volatile IndexWriter writer;
        private volatile RepositoryIndexer indexer;
        private volatile RepositoryWatcher watcher;
        private volatile String unavailable;

        private Project(Path root) {
            this.root = root;
        }

        /** The canonical root of the project. */
        public Path root() {
            return root;
        }

        /** Completes when the index is open, before it is brought up to date; tools can then search it. */
        public CompletableFuture<Project> opened() {
            return opened;
        }

        /** Completes when the first pass is over. */
        public CompletableFuture<Void> scanned() {
            return scanned;
        }

        /** Why the index cannot be used, if it could not be opened. */
        public Optional<String> unavailable() {
            return Optional.ofNullable(unavailable);
        }

        private boolean failed() {
            return opened.isCompletedExceptionally();
        }

        /** The indexer; only once {@link #opened()} is complete. */
        public RepositoryIndexer indexer() {
            return indexer;
        }

        /** The writer of the index; only once {@link #opened()} is complete. */
        public IndexWriter writer() {
            return writer;
        }

        private ExcludedPaths excluded() {
            return new ExcludedPaths(List.of(root.resolve(INDEX_FOLDER)));
        }

        private void open() throws IOException {
            Path folder = Files.createDirectories(root.resolve(INDEX_FOLDER));
            IndexWriterConfig config = new IndexWriterConfig(IndexAnalyzers.perField());
            config.setSimilarity(IndexSimilarities.perField());
            Directory directory = IndexDirectories.open(folder);
            try {
                writer = new IndexWriter(directory, config);
            } catch (IOException | RuntimeException x) {
                closeQuietly(directory);
                throw x;
            }
            try {
                indexer = new RepositoryIndexer(writer, new SymbolExtractor(), new SpecSectionSplitter(),
                    (file, error) -> LOG.warn("Cannot index {}: {}", file, error.toString()), excluded(),
                    new IndexingListener() { });
            } catch (IOException | RuntimeException x) {
                closeQuietly(writer);
                throw x;
            }
        }

        private void watch(Duration debounce) throws IOException {
            watcher = new RepositoryWatcher(indexer, List.of(root), debounce,
                error -> LOG.warn("Watching {} failed: {}", root, error.toString()), excluded(),
                new IndexingListener() { });
            watcher.start();
        }

        private void close() {
            closeQuietly(watcher);
            closeQuietly(indexer);
            closeQuietly(writer);
        }

        private void closeQuietly(java.io.Closeable closeable) {
            try {
                if (closeable != null) {
                    closeable.close();
                }
            } catch (IOException x) {
                LOG.warn("Cannot close the index of {}: {}", root, x.toString());
            }
        }
    }
}
