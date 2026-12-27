package ste.uzzo.mcp.server.indexer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.TermQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import ste.uzzo.kb.indexer.pipeline.IndexDirectories;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** Opening, scanning and watching the index of a project (indexer/US-000049). */
@ExtendWith(OutputCaptureExtension.class)
class ProjectIndexesTest {

    private static final Duration WAIT = Duration.ofSeconds(60);

    @TempDir
    Path base;

    private final AtomicInteger loaded = new AtomicInteger();
    private ProjectIndexes indexes;

    @BeforeEach
    void setup() {
        indexes = new ProjectIndexes(() -> {
            loaded.incrementAndGet();
            return text -> new float[384];
        }, Duration.ofMillis(100));
    }

    @AfterEach
    void teardown() {
        indexes.close();
    }

    private Path project(String name) throws IOException {
        Path project = Files.createDirectories(base.resolve(name));
        Files.writeString(project.resolve("Invoice.java"), "class Invoice { void pay() {} }");
        return project;
    }

    private long files(ProjectIndexes.Project project, String path) throws IOException {
        IndexSearcher searcher = project.indexer().acquireSearcher();
        try {
            return searcher.count(new org.apache.lucene.search.BooleanQuery.Builder()
                .add(new TermQuery(new Term("path", path)), org.apache.lucene.search.BooleanClause.Occur.MUST)
                .add(new TermQuery(new Term("type", "file")), org.apache.lucene.search.BooleanClause.Occur.MUST).build());
        } finally {
            project.indexer().releaseSearcher(searcher);
        }
    }

    private void eventually(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + WAIT.toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(50);
        }
        then(condition.getAsBoolean()).isTrue();
    }

    @Test
    void the_first_registration_creates_the_index_and_returns_without_waiting() throws Exception {
        Path project = project("viber");
        CountDownLatch release = new CountDownLatch(1);
        indexes.close();
        indexes = new ProjectIndexes(() -> {
            try {
                release.await();
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            return text -> new float[384];
        }, Duration.ofMillis(100));

        ProjectIndexes.Project opened = indexes.open(project);

        then(opened.scanned()).isNotDone();
        release.countDown();
        opened.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        then(project.resolve(".uzzo-index")).isDirectory();
        then(files(opened, "Invoice.java")).isEqualTo(1);
    }

    @Test
    void the_index_can_be_searched_while_the_first_scan_runs() throws Exception {
        Path project = project("viber");
        CountDownLatch release = new CountDownLatch(1);
        indexes.close();
        indexes = new ProjectIndexes(() -> {
            try {
                release.await();
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            return text -> new float[384];
        }, Duration.ofMillis(100));

        ProjectIndexes.Project opened = indexes.open(project);
        CompletableFuture<ProjectIndexes.Project> ready = opened.opened();

        then(ready.get(WAIT.toSeconds(), TimeUnit.SECONDS)).isSameAs(opened);
        then(files(opened, "Invoice.java")).isZero();
        release.countDown();
    }

    @Test
    void an_existing_index_is_brought_up_to_date() throws Exception {
        Path project = project("viber");
        Files.writeString(project.resolve("Old.java"), "class Old {}");
        indexes.open(project).scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        indexes.close();
        Files.delete(project.resolve("Old.java"));
        Files.writeString(project.resolve("New.java"), "class New {}");
        indexes = new ProjectIndexes(() -> text -> new float[384], Duration.ofMillis(100));

        ProjectIndexes.Project reopened = indexes.open(project);
        reopened.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);

        then(files(reopened, "New.java")).isEqualTo(1);
        then(files(reopened, "Old.java")).isZero();
        then(files(reopened, "Invoice.java")).isEqualTo(1);
    }

    @Test
    void a_later_registration_shares_the_index_without_a_new_scan() throws Exception {
        Path project = project("viber");

        ProjectIndexes.Project first = indexes.open(project);
        first.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        ProjectIndexes.Project second = indexes.open(project);

        then(second).isSameAs(first);
        then(second.scanned()).isSameAs(first.scanned());
    }

    @Test
    void the_same_project_through_a_link_or_dots_is_one_index() throws Exception {
        Path project = project("viber");
        Path link = Files.createSymbolicLink(base.resolve("link"), project);
        Path dots = base.resolve("other").resolve("..").resolve("viber");
        Files.createDirectories(base.resolve("other"));

        ProjectIndexes.Project first = indexes.open(project);

        then(indexes.open(link)).isSameAs(first);
        then(indexes.open(dots)).isSameAs(first);
        then(indexes.open(project("sibling"))).isNotSameAs(first);
    }

    @Test
    void the_embedding_model_is_loaded_once_for_all_projects() throws Exception {
        indexes.open(project("a")).scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        indexes.open(project("b")).scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);

        indexes.embeddings();
        indexes.embeddings();

        then(loaded).hasValue(1);
    }

    @Test
    void the_index_folder_is_not_indexed_and_triggers_no_pass() throws Exception {
        Path project = project("viber");
        ProjectIndexes.Project opened = indexes.open(project);
        opened.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);

        then(files(opened, ".uzzo-index/segments_1")).isZero();
        then(Files.walk(project.resolve(".uzzo-index")).count()).isGreaterThan(1);
    }

    @Test
    void the_watcher_picks_up_changes_while_the_server_runs() throws Exception {
        Path project = project("viber");
        ProjectIndexes.Project opened = indexes.open(project);
        opened.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);

        Files.writeString(project.resolve("Later.java"), "class Later {}");

        eventually(() -> {
            try {
                return files(opened, "Later.java") == 1;
            } catch (IOException x) {
                return false;
            }
        });
    }

    @Test
    void nothing_is_opened_until_an_agent_registers_and_it_stays_open_when_the_session_ends() throws Exception {
        Path project = project("viber");
        java.time.Clock clock = java.time.Clock.systemUTC();
        ste.uzzo.mcp.server.sandbox.SessionRegistry sessions = new ste.uzzo.mcp.server.sandbox.SessionRegistry(clock, Duration.ofMinutes(30));
        ste.uzzo.mcp.server.tools.AgentRegistration registration = new ste.uzzo.mcp.server.tools.AgentRegistration(
            request -> ste.uzzo.mcp.server.approval.Decisions.all(request, ste.uzzo.mcp.server.approval.Decision.granted(ste.uzzo.mcp.server.sandbox.Lifetime.SESSION)),
            new ste.uzzo.mcp.server.sandbox.GrantStore(clock, sessions), sessions);
        indexes.listenTo(registration);
        then(project.resolve(".uzzo-index")).doesNotExist();

        sessions.touch("S1");
        registration.register("S1", "Coder", "7a84b3ea-eddb-11f1-ae82-976b6c1f3868", project.toString(), java.util.List.of());
        eventually(() -> Files.isDirectory(project.resolve(".uzzo-index")));
        sessions.end("S1");

        ProjectIndexes.Project opened = indexes.open(project);
        opened.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        then(files(opened, "Invoice.java")).isEqualTo(1);
        then(opened.scanned()).isCompleted();
    }

    private ProjectIndexes.Project failedOpening(Path project) throws Exception {
        ProjectIndexes.Project failed = indexes.open(project);
        thenThrownBy(() -> failed.opened().get(WAIT.toSeconds(), TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class);
        return failed;
    }

    @Test
    void an_index_locked_by_another_process_is_unavailable_with_its_reason(CapturedOutput output) throws Exception {
        Path project = project("viber");
        Path folder = Files.createDirectories(project.resolve(".uzzo-index"));
        try (IndexWriter other = new IndexWriter(IndexDirectories.open(folder), new IndexWriterConfig())) {
            ProjectIndexes.Project failed = failedOpening(project);

            then(failed.unavailable()).hasValueSatisfying(reason -> then(reason).contains("locked by another process").doesNotContain("\n"));
            then(output.getAll()).contains("SEVERE").contains(project.toRealPath().toString());
        }
    }

    @Test
    void a_corrupt_index_is_unavailable_with_its_reason() throws Exception {
        Path project = project("viber");
        indexes.open(project).scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        indexes.close();
        try (var files = Files.list(project.resolve(".uzzo-index"))) {
            for (Path file : files.filter(f -> f.getFileName().toString().startsWith("segments_")).toList()) {
                Files.write(file, new byte[] {1, 2, 3, 4, 5, 6, 7, 8});
            }
        }
        indexes = new ProjectIndexes(() -> text -> new float[384], Duration.ofMillis(100));

        then(failedOpening(project).unavailable()).hasValueSatisfying(reason -> then(reason).contains("corrupt"));
    }

    @Test
    void a_project_directory_that_cannot_be_written_is_unavailable_with_its_reason() throws Exception {
        Path project = project("viber");
        project.toFile().setWritable(false);
        try {
            then(failedOpening(project).unavailable()).hasValueSatisfying(reason -> then(reason).contains("cannot be created or opened"));
        } finally {
            project.toFile().setWritable(true);
        }
    }

    @Test
    void a_failure_is_remembered_until_the_project_is_registered_again() throws Exception {
        Path project = project("viber");
        project.toFile().setWritable(false);
        ProjectIndexes.Project failed;
        try {
            failed = failedOpening(project);
            then(indexes.current(project)).isSameAs(failed);
        } finally {
            project.toFile().setWritable(true);
        }

        then(indexes.current(project)).isSameAs(failed);
        ProjectIndexes.Project again = indexes.open(project);

        then(again).isNotSameAs(failed);
        then(again.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS)).isNull();
        then(again.unavailable()).isEmpty();
    }

    @Test
    void a_failing_scan_is_logged_and_the_index_stays_open(CapturedOutput output) throws Exception {
        Path project = project("viber");
        CountDownLatch release = new CountDownLatch(1);
        indexes.close();
        indexes = new ProjectIndexes(() -> {
            try {
                release.await();
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            return text -> new float[384];
        }, Duration.ofMillis(100));
        ProjectIndexes.Project opened = indexes.open(project);
        opened.opened().get(WAIT.toSeconds(), TimeUnit.SECONDS);

        project.toFile().setReadable(false);
        try {
            release.countDown();
            thenThrownBy(() -> opened.scanned().get(WAIT.toSeconds(), TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class);
        } finally {
            project.toFile().setReadable(true);
        }

        then(output.getAll()).contains("SEVERE").contains(project.toRealPath().toString());
        then(opened.writer().isOpen()).isTrue();
        then(opened.unavailable()).isEmpty();
        then(files(opened, "Invoice.java")).isZero();
    }
}
