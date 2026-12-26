package ste.uzzo.mcp.server.indexer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ste.uzzo.kb.indexer.embedding.EmbeddingGenerator;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** Closing the indexes when the server stops (indexer/US-000051). */
class ProjectIndexesShutdownTest implements IndexTestSupport {

    @TempDir
    Path base;

    @Test
    void every_index_is_committed_closed_and_unlocked() throws Exception {
        Path first = project(base, "a");
        Path second = project(base, "b");
        ProjectIndexes indexes = indexes();
        ProjectIndexes.Project a = scanned(indexes, first);
        ProjectIndexes.Project b = scanned(indexes, second);

        indexes.close();

        then(a.writer().isOpen()).isFalse();
        then(b.writer().isOpen()).isFalse();
        then(committed(first, "Invoice.java")).isEqualTo(1);
        then(committed(second, "Invoice.java")).isEqualTo(1);
        unlocked(first);
        unlocked(second);
    }

    /** Holds the thread that logs a line containing the text, until released. */
    private static final class Gate extends java.util.logging.Handler {
        final CountDownLatch reached = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        private final String text;

        Gate(String text) {
            this.text = text;
        }

        @Override
        public void publish(LogRecord record) {
            if (record.getMessage().contains(text)) {
                reached.countDown();
                    boolean interrupted = false;
                    while (release.getCount() > 0) {
                        try {
                            release.await();
                        } catch (InterruptedException x) {
                            interrupted = true;
                        }
                    }
                    if (interrupted) {
                        Thread.currentThread().interrupt();
                    }
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    private void closeWaitsFor(Gate gate, ProjectIndexes indexes) throws Exception {
        then(gate.reached.await(30, TimeUnit.SECONDS)).isTrue();
        Thread closing = new Thread(indexes::close);
        closing.start();
        closing.join(500);
        then(closing.isAlive()).isTrue();
        gate.release.countDown();
        closing.join(30_000);
        then(closing.isAlive()).isFalse();
    }

    @Test
    void the_first_scan_is_abandoned_without_waiting_for_it() throws Exception {
        Path project = project(base, "a");
        java.util.logging.Logger logger = java.util.logging.Logger.getLogger(ProjectIndexes.class.getName());
        Gate gate = new Gate("rescan started");
        logger.addHandler(gate);
        try (LogRecorder log = new LogRecorder(Level.INFO)) {
            ProjectIndexes indexes = indexes();
            ProjectIndexes.Project opened = indexes.open(project);
            then(gate.reached.await(30, TimeUnit.SECONDS)).isTrue();

            indexes.close();

            unlocked(project);
            gate.release.countDown();
            thenThrownBy(() -> opened.scanned().get(30, TimeUnit.SECONDS))
                .isInstanceOf(java.util.concurrent.ExecutionException.class);
            eventually(() -> log.lines().stream().anyMatch(line -> line.contains("rescan abandoned")));
            then(log.lines()).noneSatisfy(line -> then(line).startsWith("SEVERE"));
        } finally {
            logger.removeHandler(gate);
        }
    }

    @Test
    void a_shutdown_in_the_middle_of_a_scan_leaves_a_usable_index() throws Exception {
        for (int round = 0; round < 5; ++round) {
            Path project = project(base, "big" + round);
            for (int i = 0; i < 300; ++i) {
                Files.writeString(project.resolve("C" + i + ".java"), "class C" + i + " { void m" + i + "() {} }");
            }
            ProjectIndexes indexes = indexes();
            indexes.open(project).opened().get(30, TimeUnit.SECONDS);
            Thread.sleep(40L * round);

            indexes.close();

            unlocked(project);
            try (ProjectIndexes next = indexes()) {
                then(scanned(next, project).unavailable()).isEmpty();
            }
            then(committed(project, "C299.java")).isEqualTo(1);
        }
    }

    @Test
    void a_running_watcher_pass_finishes_before_its_index_is_closed() throws Exception {
        Path project = project(base, "a");
        java.util.logging.Logger logger = java.util.logging.Logger.getLogger(ProjectIndexes.class.getName());
        ProjectIndexes indexes = indexes();
        scanned(indexes, project);
        Gate gate = new Gate("rescan started");
        logger.addHandler(gate);
        try {
            Files.writeString(project.resolve("Later.java"), "class Later {}");

            closeWaitsFor(gate, indexes);

            then(committed(project, "Later.java")).isEqualTo(1);
        } finally {
            logger.removeHandler(gate);
        }
    }

    @Test
    void an_index_that_fails_to_close_does_not_stop_the_others() throws Exception {
        Path broken = project(base, "broken");
        Path fine = project(base, "fine");
        ProjectIndexes indexes = indexes();
        ProjectIndexes.Project failing = scanned(indexes, broken);
        ProjectIndexes.Project other = scanned(indexes, fine);
        Path folder = broken.resolve(ProjectIndexes.INDEX_FOLDER);

        try (LogRecorder log = new LogRecorder(Level.INFO)) {
            folder.toFile().setWritable(false);
            try {
                indexes.close();
            } finally {
                folder.toFile().setWritable(true);
            }

            String name = broken.toRealPath().toString();
            then(log.lines()).anySatisfy(line -> then(line).startsWith("SEVERE").contains(name));
        }
        then(failing.writer().isOpen()).isFalse();
        then(other.writer().isOpen()).isFalse();
        then(committed(fine, "Invoice.java")).isEqualTo(1);
        unlocked(broken);
        unlocked(fine);
    }

    @Test
    void the_next_start_opens_the_index_without_a_lock_error() throws Exception {
        Path project = project(base, "a");
        ProjectIndexes indexes = indexes();
        scanned(indexes, project);
        indexes.close();

        try (ProjectIndexes next = indexes()) {
            then(scanned(next, project).unavailable()).isEmpty();
        }
    }

    @Test
    void the_embedding_model_is_released_after_the_indexes() throws Exception {
        Path project = project(base, "a");
        AtomicReference<ProjectIndexes.Project> opened = new AtomicReference<>();
        AtomicReference<Boolean> writerOpenAtRelease = new AtomicReference<>();
        class Model implements EmbeddingGenerator, AutoCloseable {
            @Override
            public float[] embed(String text) {
                return new float[384];
            }

            @Override
            public void close() {
                writerOpenAtRelease.set(opened.get().writer().isOpen());
            }
        }
        ProjectIndexes indexes = new ProjectIndexes(Model::new, DEBOUNCE);
        opened.set(scanned(indexes, project));

        indexes.close();

        then(writerOpenAtRelease.get()).isFalse();
    }

    @Test
    void nothing_is_opened_after_the_shutdown() throws Exception {
        Path project = project(base, "a");
        ProjectIndexes indexes = indexes();
        indexes.close();

        thenThrownBy(() -> indexes.open(project)).isInstanceOf(IllegalStateException.class);
        then(project.resolve(ProjectIndexes.INDEX_FOLDER)).doesNotExist();
    }
}
