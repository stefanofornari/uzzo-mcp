package ste.uzzo.mcp.server.indexer;

import java.nio.charset.CharacterCodingException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;

import ste.uzzo.kb.indexer.pipeline.IndexFileResult;
import ste.uzzo.kb.indexer.pipeline.IndexingListener;

/**
 * What the server log says about the index of one project (indexer/US-000052).
 *
 * <p>No line holds content of the project: in particular the message of the error of a file is never
 * logged, as a parse error quotes the source. Nothing here throws, since the indexer and the watcher do
 * not protect all their calls: a broken log must not stop them.
 */
final class IndexerLog implements IndexingListener {

    private static final String NOT_UTF8 = "not valid UTF-8 text";
    private static final String NOT_PARSED = "cannot be parsed";
    private static final Pattern POSITION = Pattern.compile("\\(line \\d+,col \\d+\\)");

    private final Logger log;
    private final Path root;
    private final String project;
    private final BooleanSupplier stopping;
    private final Map<Path, Exception> errors = new ConcurrentHashMap<>();

    /**
     * @param stopping whether the server is shutting down, when what fails was abandoned on purpose
     */
    IndexerLog(Logger log, Path root, BooleanSupplier stopping) {
        this.log = log;
        this.root = root;
        this.project = oneLine(root.toString());
        this.stopping = stopping;
    }

    void opened(Path folder, boolean existing) {
        safely(() -> log.info("Index of {} opened in {} ({} index)", project, oneLine(folder.toString()),
            existing ? "existing" : "new"));
    }

    @Override
    public void rescanStarted(Path base) {
        safely(() -> log.info("Index of {}: rescan started", project));
    }

    @Override
    public void fileProcessed(Path base, String relativePath, IndexFileResult result) {
        Exception error = errors.remove(base.resolve(relativePath));
        safely(() -> {
            String file = oneLine(relativePath);
            log.debug("Index of {}: {} {}", project, file, result.status());
            if (result.status() == IndexFileResult.Status.FAILED && !stopping.getAsBoolean()) {
                String reason = reason(error, result.reason());
                // files that are not text or that the parser refuses are expected, and can be many
                if (reason.equals(NOT_UTF8) || reason.startsWith(NOT_PARSED)) {
                    log.debug("Index of {}: cannot index {}: {}", project, file, reason);
                } else {
                    log.warn("Index of {}: cannot index {}: {}", project, file, reason);
                }
            }
        });
    }

    @Override
    public void rescanEnded(Path base, RescanSummary summary) {
        safely(() -> {
            if (summary.failure() == null) {
                log.info("Index of {}: rescan ended, indexed {}, unchanged {}, removed {}, ignored {}, failed {}, in {} ms",
                    project, summary.indexed(), summary.unchanged(), summary.removed(), summary.ignored(),
                    summary.failed(), summary.elapsed().toMillis());
            } else if (stopping.getAsBoolean()) {
                log.info("Index of {}: rescan abandoned, the server is stopping", project);
            } else {
                log.error("Index of {}: rescan failed after {} ms: {}", project, summary.elapsed().toMillis(),
                    oneLine(summary.failure().toString()));
            }
        });
    }

    @Override
    public void watcherPassTriggered(Path base) {
        safely(() -> log.debug("Index of {}: watcher pass triggered", project));
    }

    /** The {@code onFileError} of the indexer; the line of a file is written by {@link #fileProcessed}. */
    void fileError(Path file, Exception error) {
        if (file.equals(root)) { // the indexer reports a failure of this listener on the root
            safely(() -> log.warn("Index of {}: cannot log the indexing: {}", project, error.getClass().getSimpleName()));
        } else {
            errors.put(file, error);
        }
    }

    void watcherStarted() {
        safely(() -> log.info("Index of {}: watcher started", project));
    }

    void watcherStopped() {
        safely(() -> log.info("Index of {}: watcher stopped", project));
    }

    void watchingFailed(Exception error) {
        safely(() -> log.warn("Index of {}: watching failed: {}", project, oneLine(error.toString())));
    }

    void closed() {
        safely(() -> log.info("Index of {}: index closed", project));
    }

    void cannotOpen(String reason, Exception error) {
        safely(() -> {
            if (stopping.getAsBoolean()) {
                log.info("Index of {}: not opened, the server is stopping", project);
            } else {
                log.error("Cannot open the index of {}: {}", project, reason, error);
            }
        });
    }

    void cannotStart(Exception error) {
        safely(() -> {
            if (!stopping.getAsBoolean()) {
                log.error("Cannot index {}", project, error);
            }
        });
    }

    void cannotClose(String what, Exception error) {
        safely(() -> log.error("Index of {}: cannot {}: {}", project, what, oneLine(error.toString())));
    }

    private String reason(Exception error, String message) {
        if (error instanceof CharacterCodingException) {
            return NOT_UTF8;
        }
        if (error instanceof AccessDeniedException) {
            return "access denied";
        }
        if (error instanceof NoSuchFileException) {
            return "file not found";
        }
        // only the position is taken from the message, the rest may quote the file
        Matcher position = POSITION.matcher(message);
        if (position.find()) {
            return NOT_PARSED + " " + position.group();
        }
        if (error != null && error.getClass().getSimpleName().equals("ParseProblemException")) {
            return NOT_PARSED;
        }
        return error == null ? "cannot be indexed" : error.getClass().getSimpleName();
    }

    private String oneLine(String text) {
        return text.replaceAll("\\p{Cntrl}+", " ");
    }

    private void safely(Runnable logging) {
        try {
            logging.run();
        } catch (RuntimeException x) {
            // there is nowhere left to tell that the log is broken
        }
    }
}
