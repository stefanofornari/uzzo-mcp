package ste.uzzo.mcp.server.indexer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.TermQuery;
import ste.uzzo.kb.indexer.pipeline.IndexDirectories;

import static org.assertj.core.api.BDDAssertions.then;

/** What the tests of the shutdown and of the logging of the indexes share. */
interface IndexTestSupport {

    Duration DEBOUNCE = Duration.ofMillis(100);

    default Path project(Path base, String name) throws IOException {
        Path project = Files.createDirectories(base.resolve(name));
        Files.writeString(project.resolve("Invoice.java"), "class Invoice { void pay() {} }");
        return project;
    }

    default ProjectIndexes indexes() {
        return new ProjectIndexes(() -> text -> new float[384], DEBOUNCE);
    }

    default ProjectIndexes.Project scanned(ProjectIndexes indexes, Path project) throws Exception {
        ProjectIndexes.Project opened = indexes.open(project);
        opened.scanned().get(60, TimeUnit.SECONDS);
        return opened;
    }

    /** How many committed documents the index on disk has for the file. */
    default int committed(Path project, String file) throws IOException {
        try (var directory = IndexDirectories.open(project.resolve(ProjectIndexes.INDEX_FOLDER));
             DirectoryReader reader = DirectoryReader.open(directory)) {
            return new IndexSearcher(reader).count(new TermQuery(new Term("id", "file:" + file)));
        }
    }

    /** Fails if somebody still holds the lock of the index. */
    default void unlocked(Path project) throws IOException {
        try (var directory = IndexDirectories.open(project.resolve(ProjectIndexes.INDEX_FOLDER));
             IndexWriter writer = new IndexWriter(directory, new IndexWriterConfig())) {
            then(writer.isOpen()).isTrue();
        }
    }

    default void eventually(BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(50);
        }
        then(condition.getAsBoolean()).isTrue();
    }
}
