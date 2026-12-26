# US-000048 notes

- The spike outcome is in `../scope.md`. The server hands `RepositoryIndexer`, `IndexWriter` and `EmbeddingGenerator` to the tool constructor (`ToolConstructors`), so the shaded jar needs no changes; the constructor is chosen by the most parameters it can be given.
- Everything that needs server rights runs in server code: the index is opened by `ProjectIndexes` (US-000049) and the ONNX model is loaded by the calling thread before the tool is constructed.
- A session without an agent (or a server without `ProjectIndexes`) gets "register the agent with its project first" when the tool is created. The failed instance is not kept, so the next call after registering works.
- `jvm` gained `accessDeclaredMembers` and `modifyThread`; they apply to every tool on the stack like the other operations.
- Meaning search only finds documents that carry an embedding, and embeddings are written by `AddSummary` (class, file and spec section documents), not at indexing time. A fresh index answers keyword searches only.
- `IndexFile` returns `UNCHANGED` when the watcher got to the file first, so the test accepts it too.
- The tests run the shaded jar copied to `target/test-tools` at `generate-test-resources`; `android-json` is excluded from the test classpath because its `org.json` shadows the jar's.
- Scenario "The tools stay inside the sandbox" is covered by the sandbox suites (`DenyByDefaultTest`, `ToolGrantsFileTest`), which apply to any tool jar; no indexer-specific test repeats them. Scenario "Read access to the project is enough" was narrowed to the read-only tools, since `AddSummary` and `IndexFile` need `fs:rw` on the index folder (note 4).
