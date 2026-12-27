# Project Name: UzzoMCP Server — domain "indexer"
**Version:** 0.0.0-SNAPSHOT

## Overall Description
The indexer domain brings the `IndexerTools` of uzzo-llm (`uzz/library/uzzo-llm/README.md`, section IndexerTools: `Search`, `FetchSnippet`, `Outline`, `Neighbors`, `RepoMap`, `AddSummary`, `IndexFile`) to the server and owns the lifecycle of the Lucene index behind them. The tools navigate a repository through its index instead of reading every file; the index is built by [Uzzo Indexer](https://github.com/stefanofornari/uzzo-indexer) (`RepositoryIndexer`, `RepositoryWatcher`, `IndexWriter`, `EmbeddingGenerator`). Sandboxing, grants, sessions and the tool-grants file belong to the main scope (`uzz/stories/scope.md`); the tools domain (`uzz/stories/tools/scope.md`) says how tools are packaged and created. This scope only adds what the indexer needs from them. This is a deliberately simple first version: the points left out are listed under "Out-of-Scope".

**The application owns the index (decision).** `IndexerTools` does not create the indexer: the application opens the index, runs the indexing, watches the repository and closes everything. In the server, that application is the server itself. Lucene, uzzo-indexer and the embedding model are on the server classpath, not in the tool jar, and run with the privileges of the server; the sandbox cannot be asked to allow what tool code must never get (native libraries, memory mapping and writing of index files, threads for merges). The server creates the objects and gives them to the tool's constructor next to the base directory of the agent's project; the tool jar stays thin (`uzzo-llm-tools.jar!ste.llm.tools.indexer.IndexerTools`). How the server hands the objects to the constructor, and how the calls cross from the tool's stack into server code (the tool frames stay on the stack), is settled by the spike described below.

**One index per project, stored in the project (decision).** Every project, identified by the canonical path of its base directory, has its own index, in the folder `.uzzo-index` inside the project directory, as in the uzzo-llm example. Nothing is configured: there is no index directory setting and no per-user data folder. The folder is created by the server when missing. Lucene allows one writer per index, so all sessions on the same project share the same index, `IndexWriter`, `RepositoryIndexer` and `RepositoryWatcher`; the embedding model is loaded once and shared by all projects. The folder is part of the project, so the person decides whether to keep it out of version control (the server does not edit `.gitignore`), and removing the index is deleting the folder while the server does not use it.

**Lifecycle (decision).**
- *Server startup:* nothing is opened or indexed. The server does not know any project until an agent registers one.
- *First registration of a project:* when an agent registers a project that has no open index in this server run, the server creates or opens `.uzzo-index` there, runs a full rescan (`reindex`, which only touches what is new, changed or deleted since the last run, so an existing index is brought up to date, not rebuilt) and starts the watcher, in the background. Registration does not wait for the rescan, and tool calls made meanwhile answer from what is already indexed (`Search` and the others never wait). Later registrations of the same project, in the same or other sessions, share the open index and do not rescan.
- *Session end:* the index stays open, so the watcher keeps it up to date for the next agent of the project.
- *Server shutdown:* watchers are stopped, pending work is committed and the writers are closed, so that the lock files do not stay behind. A lock left by a crash (or by a second server on the same project) is reported by Lucene as a clear error; the project is then without index, with an ERROR line, until the lock is removed (no automatic repair).
- *Failures:* a project directory that cannot be written, an index that cannot be opened or is corrupt, is logged (ERROR) and the indexer tools of that project answer with a clear tool error; this does not stop the server, does not fail the registration and does not affect other projects. A failing rescan or watcher is logged and does not close the index.
- *Changes made outside the server* (editors, git) while the server is not running are picked up by the rescan at the next first registration; while it is running, by the watcher.
- *What is indexed:* only the project directory the agent registered. The `.uzzo-index` folder itself must never be indexed or trigger the watcher; uzzo-indexer has no hardcoded index folder, so the server tells `RepositoryIndexer` and `RepositoryWatcher` to exclude `.uzzo-index` through the excluded paths that uzzo-indexer provides (see "Dependencies on uzzo-indexer").

**Logging of indexer activity (decision).** What the indexer does is visible in the server log, in the server's own logging (not the tool-call logging of `server/US-000020`, which is about calls). The server implements the `IndexingListener` of uzzo-indexer and gives it to each project's `RepositoryIndexer` and `RepositoryWatcher`; it logs at INFO: an index opened (project, folder, whether new or existing), the start and the end of each rescan (`rescanStarted`, `rescanEnded`) with the counts of files indexed, unchanged, removed, ignored and failed and the elapsed time, the watcher started and stopped, and the index closed at shutdown; at WARN: a file that failed to index (path and reason, from `fileProcessed` with `FAILED`); at ERROR: a rescan that ended with a failure, and an index that cannot be opened, locked or corrupt (see Failures). Each line names the project. Per-file outcomes (`fileProcessed`) and watcher-triggered passes (`watcherPassTriggered`) are logged at DEBUG, so that the default level stays quiet. The listener is quick and thread-safe, since it is called from the indexing thread for every file. Logs never contain file contents, snippets, summaries or queries.

**Sandbox grants for the tools.**
- *Tool grants file (administrator):* `IndexerTools` reads system properties that Lucene and JavaParser need (`java.vendor`, `os.name`, `os.arch`, `line.separator`, the `lucene.*` and `org.apache.lucene.*` settings, and so on); the tool declares them with `@ToolResources` and the shipped `config/tool-grants.json` lists them for the tool (`sysprops`, mode `r`; the entry is added together with this scope). No environment variable is needed. The spike showed that the entry also lists the `jvm` operations `accessDeclaredMembers` (the tool methods read their parameter annotations on every call) and `modifyThread` (Lucene's threads during writes); both are new operations of the `jvm` resource, to be added to the grants file syntax and to the sandbox together with the entry.
- *Agent grants (requested at registration):* read access to its own project directory (`fs:r:<project base dir>`), which `IndexFile`, `FetchSnippet` and `Outline` need to read files, and read-write access to the index folder (`fs:rw:<project base dir>/.uzzo-index`), which `AddSummary` and `IndexFile` need: the sandbox judges the whole stack, so Lucene's writes triggered by a tool call are tool writes (decision: the grant is relaxed from "nothing else"; the server still never lets a tool write elsewhere in the project). The folder is outside what the tools need to write otherwise; an agent that also holds `fs:rw` on the project could reach `.uzzo-index` with other tools; protecting the folder from other tool code is not part of this version. An agent without the read grant gets tool errors from the denied reads; the index is still maintained by the server's watcher, which does not depend on the agent's grants.

**Dependencies on uzzo-indexer.** The changes the server needed are delivered in uzzo-indexer (`runtime/US-000020` and `runtime/US-000021` of that project) and installed, so this scope uses them as they are: `ExcludedPaths` (given to `RepositoryIndexer` and `RepositoryWatcher`; the server gives it the `.uzzo-index` folder of the project) and `IndexingListener` (`rescanStarted`, `fileProcessed`, `rescanEnded`, `watcherPassTriggered`). The existing error callbacks `onFileError` and `errorHandler` are always given (never the silent defaults) and log at WARN/ERROR as described above.

**Spike first.** The first task of `indexer/US-000048`, before the rest is built, is a spike that proves that `IndexerTools` works under the sandbox with a server-owned index: the call from a tool method into `IndexWriter`/Lucene (commit and merges on background threads, memory mapping) and into the ONNX embedding model (native library loaded once by the server) with the tool's frames on the stack, from the shaded `uzzo-llm-tools.jar` loaded by its `ToolClassLoader`; it settles how the objects are given to the constructor (their types come from the server's class loader, the tool jar is loaded by its own) and which crossing mechanism the calls need. The outcome can change the grants and the decisions above and is written into the scope.

**Spike outcome (2026-12-25, `indexer/US-000048`): the design works, with more grants than first planned.** Tried with the shaded `uzzo-llm` jar named `uzzo-llm-tools.jar` and loaded by a `ToolClassLoader` whose parent is the server's loader; Lucene, uzzo-indexer and the ONNX model on the server classpath, so the `IndexWriter`, `RepositoryIndexer` and `EmbeddingGenerator` given to the tool are the server's own types (the loader is parent-first, so types are shared and a plain constructor call is the hand-over: no proxy and no crossing mechanism is needed). The index was opened, filled and kept open by server code. All seven tools worked, including `AddSummary` (then `Search` finds the summary), `IndexFile` (then `Search` finds the new file) and a meaning match in `Search`, with:
- the shipped `sysprops` entry (enough for the reads of Lucene and JavaParser);
- in the grants file, `jvm` operations `accessDeclaredMembers` and `modifyThread`, which the sandbox does not know yet (`jvm` lists only `shutdownHooks` and `setContextClassLoader`);
- from the agent, `fs:r:<project>` and `fs:rw:<project>/.uzzo-index`.
What fails without them: without the `jvm` operations every call is denied (`accessDeclaredMembers`) and `IndexFile` is denied in Lucene's threads (`modifyThread`); without the `fs:rw` on the index folder, `AddSummary` and `IndexFile` are denied writing `.uzzo-index/_*.fdm`, and a denial inside Lucene's write path closes the `IndexWriter` (`AlreadyClosedException` afterwards), which breaks the index for every session of the project, so a missing write grant must be caught before the write, not after. The ONNX model needs no grant: the server loads it once, the tool only calls it.
Also found: the grants entry is matched by the jar's file name, so the jar must be named `uzzo-llm-tools.jar`; the test classpath must not hold `android-json` (a `spring-boot-starter-test` dependency), whose `org.json` shadows the one of the tool jar. The spike code was thrown away.

## In-Scope Capabilities
* **Indexer tools**:
  - [ ] `IndexerTools` of uzzo-llm (`Search`, `FetchSnippet`, `Outline`, `Neighbors`, `RepoMap`, `AddSummary`, `IndexFile`) available as server tools, created per session with the agent's project directory and the index of that project
  - [ ] Clear tool errors when the index is not available (cannot be created, opened or locked); empty results are messages, as documented in uzzo-llm
  - [ ] Spike: `IndexerTools` under the sandbox with a server-owned index and embedding model
* **Index lifecycle**:
  - [ ] Index in `.uzzo-index` of the project directory, one per project, created when missing
  - [ ] At the first registration of a project in a server run, the index is opened and fully rescanned, and the watcher is started, in the background; registration and tool calls do not wait
  - [ ] Sessions of the same project share the open index, writer, indexer and watcher; later registrations do not rescan
  - [ ] Embedding model loaded once and shared by all projects
  - [ ] At server shutdown, watchers stopped, writers committed and closed
  - [ ] Failures of one index (open, lock, rescan, watcher) are logged and isolated to its project
* **Logging**:
  - [ ] Server log lines for index opened/closed, rescan start/end with counts and elapsed time where available, watcher started/stopped, failed files and failed indexes (ERROR), each naming the project; no content in logs
  - [ ] A server `IndexingListener` given to the indexer and the watcher of every project (counts and elapsed time at INFO, per-file outcomes and watcher passes at DEBUG)
  - [ ] `.uzzo-index` given to the indexer and the watcher as an excluded path
* **Grants**:
  - [ ] `IndexerTools` entry in `config/tool-grants.json` with the system properties it reads (`sysprops`, `r`)
  - [ ] Agents request `fs:r:<project>`; nothing else is needed from them

## Out-of-Scope / Future Enhancements
* Storing indexes outside the project (a configurable index directory such as `uzzo.index.dir`, defaulting to the per-user data folder of the operating system): considered and postponed
* Reindexing and watching known projects when the server starts, so that changes made while it was down are captured without an agent registering; the rescan at first registration covers it for now
* Index housekeeping (list, remove, remove indexes of projects that no longer exist, retention by age or size, limits at startup). With the index inside the project nothing accumulates in a central place; the problem returns if indexes move to a central folder, and the stories are written then
* Closing an index when its last session ends, or after a period of inactivity (an index and its watcher stay open until the server stops)
* Protecting `.uzzo-index` from tool code that has write access to the project; editing `.gitignore`
* Indexing anything but the directory an agent registered; several directories as one project
* Progress reporting of the first indexing ("indexing in progress" in tool results)
* Automatic repair of a locked or corrupt index; a tool or API to create, drop or reindex explicitly
* Other embedding models, configuration of the model, a switch to disable the indexer
* Metrics of the indexer beyond log lines; log level configuration specific to the indexer
* Cross-file call resolution in `Neighbors` (a limit of uzzo-indexer)
* Tool-owned index (inside the tool jar under grants): the sandbox never grants native libraries or thread control

## Technical Context & Infrastructure
* **Development Toolchain**: Java 21 (LTS), Maven, Apache Lucene, uzzo-indexer (`ste.uzzo.kb.indexer`), LangChain4j in-process ONNX model `all-MiniLM-L6-v2` quantized (via `LangChain4jEmbeddingGenerator`), uzzo-llm `IndexerTools` in `uzzo-llm-tools.jar`
* **Target Systems/Platforms**: UzzoMCP server with its stack-based sandbox and session-scoped tool instances (see `uzz/stories/scope.md`)
* **Project Reference Docs**:
  - Main scope: `uzz/stories/scope.md`
  - Tools scope: `uzz/stories/tools/scope.md`
  - uzzo-llm IndexerTools: `uzz/library/uzzo-llm/README.md`
  - Project Overview: `uzz/project/overview.md`
  - Coding Standard: `uzz/project/coding_standard.md`
  - Development Framework: `uzz/project/development_framework.md`

### Keywords
* scope
* indexer
* lucene
* uzzo-indexer
* indexer-tools
* embeddings
* index-lifecycle
* uzzo-index
* file-watcher
* logging
* tool-grants
