package ste.uzzo.mcp.server.indexer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.BDDAssertions.then;

/** What the server log says about the indexes (indexer/US-000052). */
class IndexerLogTest implements IndexTestSupport {

    private static final String SECRET = "TOP_SECRET_CONTENT";

    @TempDir
    Path base;

    @Test
    void the_first_indexing_is_visible_at_the_default_level() throws Exception {
        Path project = project(base, "viber");
        String name = project.toRealPath().toString();
        try (LogRecorder log = new LogRecorder(Level.INFO); ProjectIndexes indexes = indexes()) {
            scanned(indexes, project);

            then(log.lines()).anySatisfy(line -> then(line).startsWith("INFO").contains("new index", name, ".uzz-index"));
            then(log.lines()).anySatisfy(line -> then(line).startsWith("INFO").contains("rescan started", name));
            then(log.lines()).anySatisfy(line -> then(line).startsWith("INFO").contains("rescan ended", name,
                "indexed 1, unchanged 0, removed 0, ignored 0, failed 0", " ms"));
            then(log.lines()).anySatisfy(line -> then(line).startsWith("INFO").contains("watcher started", name));
        }
    }

    @Test
    void an_index_already_there_is_reported_as_existing() throws Exception {
        Path project = project(base, "viber");
        try (ProjectIndexes indexes = indexes()) {
            scanned(indexes, project);
        }
        try (LogRecorder log = new LogRecorder(Level.INFO); ProjectIndexes indexes = indexes()) {
            scanned(indexes, project);

            then(log.lines()).anySatisfy(line -> then(line).contains("existing index"));
        }
    }

    @Test
    void a_file_that_fails_is_logged_without_its_content_as_debug_if_not_parsable() throws Exception {
        Path project = project(base, "viber");
        Files.writeString(project.resolve("Broken.java"), "class Broken { void x( { \"" + SECRET + "\" " + SECRET + " }");
        Files.write(project.resolve("Binary.java"), new byte[] {(byte) 0xff, (byte) 0xfe, (byte) 0xfd});
        try (LogRecorder log = new LogRecorder(Level.ALL); ProjectIndexes indexes = indexes()) {
            scanned(indexes, project);

            then(log.lines()).anySatisfy(line -> then(line).startsWith("FINE").contains("Broken.java", "cannot be parsed (line 1"));
            then(log.lines()).noneSatisfy(line -> then(line).startsWith("WARNING").contains("Broken.java"));
            then(log.lines()).anySatisfy(line -> then(line).startsWith("WARNING").contains("Binary.java", "not valid UTF-8"));
            then(log.lines()).anySatisfy(line -> then(line).contains("rescan ended", "failed 2"));
            then(log.lines()).noneSatisfy(line -> then(line).contains(SECRET));
        }
    }

    @Test
    void no_line_is_logged_for_single_files_at_the_default_level() throws Exception {
        Path project = project(base, "viber");
        try (LogRecorder log = new LogRecorder(Level.INFO); ProjectIndexes indexes = indexes()) {
            scanned(indexes, project);

            then(log.lines()).noneSatisfy(line -> then(line).contains("Invoice.java"));
        }
    }

    @Test
    void the_watcher_pass_and_the_outcome_of_a_file_are_logged_at_debug() throws Exception {
        Path project = project(base, "viber");
        String name = project.toRealPath().toString();
        try (LogRecorder log = new LogRecorder(Level.FINE); ProjectIndexes indexes = indexes()) {
            scanned(indexes, project);
            Files.writeString(project.resolve("Later.java"), "class Later { String s = \"" + SECRET + "\"; }");

            eventually(() -> log.lines().stream().anyMatch(line -> line.startsWith("FINE")
                && line.contains("Later.java") && line.contains("INDEXED") && line.contains(name)));
            then(log.lines()).anySatisfy(line -> then(line).startsWith("FINE").contains("watcher pass", name));
            then(log.lines()).noneSatisfy(line -> then(line).contains(SECRET));
        }
    }

    @Test
    void the_shutdown_shows_the_watcher_stopped_and_the_index_closed() throws Exception {
        Path project = project(base, "viber");
        String name = project.toRealPath().toString();
        try (LogRecorder log = new LogRecorder(Level.INFO)) {
            ProjectIndexes indexes = indexes();
            scanned(indexes, project);

            indexes.close();

            then(log.lines()).anySatisfy(line -> then(line).startsWith("INFO").contains("watcher stopped", name));
            then(log.lines()).anySatisfy(line -> then(line).startsWith("INFO").contains("index closed", name));
        }
    }

    @Test
    void a_rescan_that_fails_is_an_error() {
        try (LogRecorder log = new LogRecorder(Level.INFO)) {
            IndexerLog listener = new IndexerLog(org.slf4j.LoggerFactory.getLogger(ProjectIndexes.class), base, () -> false);

            listener.rescanEnded(base, new ste.uzzo.kb.indexer.pipeline.IndexingListener.RescanSummary(
                0, 0, 0, 0, 0, java.time.Duration.ofMillis(3), new java.io.IOException("disk full")));

            then(log.lines()).anySatisfy(line -> then(line).startsWith("SEVERE")
                .contains("rescan failed", base.toString(), "disk full"));
        }
    }

    @Test
    void a_failing_log_does_not_stop_the_indexing() throws Exception {
        Path project = project(base, "viber");
        Files.write(project.resolve("Binary.java"), new byte[] {(byte) 0xff, (byte) 0xfe});
        org.slf4j.Logger throwing = (org.slf4j.Logger) java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {org.slf4j.Logger.class}, (proxy, method, arguments) -> {
                throw new IllegalStateException("the log is broken");
            });
        ProjectIndexes indexes = new ProjectIndexes(() -> text -> new float[384], DEBOUNCE, throwing);
        ProjectIndexes.Project opened = scanned(indexes, project);
        Files.writeString(project.resolve("Later.java"), "class Later {}");
        eventually(() -> {
            try {
                var searcher = opened.indexer().acquireSearcher();
                try {
                    return searcher.count(new org.apache.lucene.search.TermQuery(
                        new org.apache.lucene.index.Term("id", "file:Later.java"))) == 1;
                } finally {
                    opened.indexer().releaseSearcher(searcher);
                }
            } catch (java.io.IOException x) {
                return false;
            }
        });

        indexes.close();

        then(committed(project, "Invoice.java")).isEqualTo(1);
        unlocked(project);
    }
}
