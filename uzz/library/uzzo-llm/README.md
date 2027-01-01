# Uzzo LLM

Uzzo LLM is a Java framework providing chat model abstractions and tooling for
LLM-powered assistants. It is built on top of [LangChain4j](https://github.com/langchain4j/langchain4j)
and offers:

- A conversation model (`Conversation`, `Chat`, and typed `ChatMessage` records) for
  structuring Viber/Actor exchanges.
- A tool framework (`Tool`, `AbstractTool`) with policy annotations
  (`@ToolPolicy`) to classify read-only vs. read-write/interactive operations.
- File system tools (`FileSystemTools`) for safe, project-scoped file read/write
  operations.
- Git tools (`GitTools`), in pure Java with [Eclipse JGit](docs/eclipse-jgit):
  status, history, commit, branches, fetch, pull and push. They never run filters
  or hooks, and only talk to the repository URL given by the application.
- Shell tools (`ShellTools`) for executing Unix commands and pipelines via
  [unix4j](https://github.com/unix4j/unix4j).
- Repository navigation tools (`IndexerTools`), built on
  [Uzzo Indexer](https://github.com/stefanofornari/uzzo-indexer): search code and
  docs by keyword and meaning, fetch snippets, outline files, follow calls, map
  the repository and keep the index up to date.
- Utility tools (`UtilTools`, `InputTool`) for echoing and interactive input.

## Requirements

- Java 21+
- Maven 3.9+

## Build

```bash
mvn clean install
```

Run the tests:

```bash
mvn test
```

### Sandbox friendly jar

`mvn package` also builds the shaded jar `target/uzzo-llm-<version>-all.jar`. Right after shading, `ste.llm.tools.jgit.JGitSandboxPatch` (a Byte Buddy build step) rewrites two JGit call sites in it so that the Git tools run under a SecurityManager based sandbox without extra grants: `Thread.setContextClassLoader(null)` in `WorkQueue` and the JVM shutdown hook in `CleanupService`. The build fails if either call is not found exactly once, for example after a JGit upgrade.

Only the `-all` jar is patched. The plain jar uses the unpatched `org.eclipse.jgit` dependency, so sandboxed use needs the `-all` jar. It therefore contains modified JGit classes, see `docs/eclipse-jgit/MODIFICATIONS.md`.

## Usage

Add the dependency to your project (once published):

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>uzzo-llm</artifactId>
    <version>0.0.0-SNAPSHOT</version>
</dependency>
```

## Tools Reference

All tools implement `ste.llm.tools.Tool` and are annotated with `@ToolPolicy`
indicating whether they are `READONLY`, `READWRITE` or `INTERACTIVE`. Tools that take a base
directory use `java.nio.file.Path`; the base directory scopes all file paths.

### ShellTools

Executes Unix commands and pipelines in a sandboxed directory. Commands are
parsed and validated; shell metacharacters (`;`, `&&`, `||`, `>`, `>>`, `<`,
`$()`, backticks, variables) are rejected. Pipes (`|`) chain commands.

**Tool:** `ExecuteShell`
```java
@Tool(name = "ExecuteShell", value = "Execute a Unix command or pipeline and return structured output")
ShellResult execute(@P("Unix command or pipeline to execute") String command)
```

**Supported commands:** `cat`, `cd`, `cut`, `echo`, `find`, `grep`, `head`,
`ls`, `sed`, `sort`, `tail`, `uniq`, `wc`, `xargs`

**Returns:** `ShellResult` with `stdout`, `stderr`, `exitCode`, `truncated`,
and size metadata. Output is truncated at 2 KB by default (configurable).

**Required Environment Access:**

ShellTools declares access to the following system properties via `@ToolResources`:

| Type | Names |
|------|-------|
| System Properties | `line.separator`, `os.name`, `user.home` |

**Example:**
```java
import java.nio.file.Path;

ShellTools shell = new ShellTools(Path.of("/project"));
ShellResult r = shell.execute("cat src/Main.java | grep -i class | head -5");
```

### FileSystemTools

Safe, project-scoped file operations. All paths are relative to the base
directory and validated to prevent directory traversal.

| Tool | Policy | Description |
|------|--------|-------------|
| `ReadFile` | READONLY | Read file content by path |
| `FindFile` | READONLY | Recursively find files matching a regex pattern |
| `RegexInFile` | READONLY | Search for a regex pattern inside a file |
| `CreateFile` | READWRITE | Create a new file with optional content |
| `DeleteFile` | READWRITE | Delete a file |
| `ListFilesInDirectory` | READONLY | List files and directories (dirs end with `/`) |
| `CreateDirectory` | READWRITE | Create a new directory |
| `DeleteDirectory` | READWRITE | Delete an empty directory |

**Example:**
```java
import java.nio.file.Path;

FileSystemTools fs = new FileSystemTools(Path.of("/project"));
String content = fs.readFile("src/Main.java");
List<String> matches = fs.findFiles("src", ".*\\.java");
fs.createFile("README.md", "# Project");
```

### GitTools

Pure Java Git operations using Eclipse JGit. No external git binary required.
External filters and hooks are never run; submodules are ignored. Remote
operations only talk to a pre-configured allowed URL with provided credentials.

**Constructors:**
```java
// Local-only
GitTools(Path basedir)
GitTools(Path basedir, int outputLimit)

// Local + remote
GitTools(Path basedir, String allowedUrl, String username, String token, int outputLimit)
```

| Tool | Policy | Description |
|------|--------|-------------|
| `GitInit` | READWRITE | Initialize a new repository at the base directory (fails if repo exists) |
| `GitStatus` | READONLY | Show branch, staged/unstaged/untracked/conflicting files |
| `GitDiff` | READONLY | Show unified diff (unstaged by default, `staged=true` for staged) |
| `GitLog` | READONLY | List latest commits (`count`, `path` optional) |
| `GitShow` | READONLY | Show commit details and diff |
| `GitBranchList` | READONLY | List local and remote branches (current marked with `*`) |
| `GitAdd` | READWRITE | Stage files (`paths` list, `.` for all) |
| `GitCommit` | READWRITE | Commit staged changes (`message` required) |
| `GitBranchCreate` | READWRITE | Create local branch at HEAD |
| `GitCheckout` | READWRITE | Switch branch (`force=true` discards local changes) |
| `GitFetch` | READWRITE | Fetch from remote (default `origin`) |
| `GitPull` | READWRITE | Fast-forward pull from upstream |
| `GitPush` | READWRITE | Push branch to remote (`force=true` overwrites remote history) |

**Required Environment Access:**

GitTools declares access to the following environment variables and system properties via `@ToolResources`:

| Type | Names |
|------|-------|
| Environment Variables | `GIT_TRACE_PERFORMANCE`, `GIT_CONFIG_NOSYSTEM`, `XDG_CONFIG_HOME`, `PATH`, `HOME`, `HOMEDRIVE`, `HOMEPATH`, `HOMESHARE`, `GIT_HTTP_USER_AGENT` (fetch, pull, push) |
| System Properties | `user.home`, `os.name`, `java.vendor`, `java.version`, `native.encoding`, `REVWALK_USE_PRIORITY_QUEUE`, `org.eclipse.jgit.util.sha1.implementation`, `org.eclipse.jgit.util.sha1.detectCollision`, `jgit.fs.debug`, `java.library.path`, `jgit.usecygpath`, `http.maxRedirects` (fetch, pull, push), `https.protocols` (fetch, pull, push) |

Some tools require more environment values as per the table below:

| Tool | Type | Names |
|------|------|-------|
| GitInit | Environment Variables | `GIT_DIR`, `GIT_COMMON_DIR`, `GIT_OBJECT_DIRECTORY`, `GIT_ALTERNATE_OBJECT_DIRECTORIES`, `GIT_WORK_TREE`, `GIT_INDEX_FILE`, `GIT_CEILING_DIRECTORIES` |
| GitCommit | Environment Variables | `GIT_AUTHOR_NAME`, `GIT_AUTHOR_EMAIL`, `GIT_COMMITTER_NAME`, `GIT_COMMITTER_EMAIL` |

**Example:**
```java
import java.nio.file.Path;

// Use the tools on an existing repository
GitTools git = new GitTools(Path.of("/project"));
git.add(List.of("src/Main.java"));
git.commit("Update main class");
git.push("origin", "main", false);

// Initialize a new repository (requires the base dir to exist, not be a repo)
GitTools git = new GitTools(Path.of("/project"));
git.init("main"); // optional branch name
```

### IndexerTools

Navigate a repository through its index instead of reading every file: search
by keyword and by meaning, read only the snippet needed, see the shape of a file,
follow calls, map the repository and record what has been understood. It is a
thin layer over [Uzzo Indexer](https://github.com/stefanofornari/uzzo-indexer),
which documents what is indexed, how, and its known limitations.

**The application owns the index.** `IndexerTools` does not provide the indexer:
the application opens the index, runs the first indexing, optionally watches the
repository for changes, and closes everything when done. The tools only read
the state of the index at the time of each call, so changes made in the
meantime are always seen.

**Constructors:**
```java
IndexerTools(Path basedir, RepositoryIndexer indexer, IndexWriter writer, EmbeddingGenerator embeddings)
IndexerTools(Path basedir, RepositoryIndexer indexer, IndexWriter writer, EmbeddingGenerator embeddings,
             int snippetLimit) // maximum characters of a snippet, default 4000
```

| Tool | Policy | Parameters | Description |
|------|--------|------------|-------------|
| `Search` | READONLY | `query`, `maxResults` | Ranked hits (`id`, `path`, `fqn`, `headingPath`, `score`) as a JSON array, never with their content |
| `FetchSnippet` | READONLY | `id` | Exact text of a code document or of a Markdown/AsciiDoc section, capped in size; a truncated text ends with `[truncated]` |
| `Outline` | READONLY | `path` | Symbols of a file (`id`, `kind`, `signature`, `firstJavadocLine`) in source order, without bodies |
| `Neighbors` | READONLY | `id`, `direction` | `callees` (names of the called methods) or `callers` (ids of the calling methods) of a method |
| `RepoMap` | READONLY | `directory` | File tree (empty or `.` for all) with the summary of each file; files without one are marked `summarized: false` |
| `AddSummary` | READWRITE | `id`, `summary`, `keywords`, `responsibilities` | Records a summary on a file, class or spec section so Search finds it and RepoMap shows it; not allowed on methods and constructors |
| `IndexFile` | READWRITE | `path` | Indexes one added, edited or deleted file before returning: `INDEXED`, `UNCHANGED`, `REMOVED`, `IGNORED` or `FAILED: reason` |

**Results and limits:**
- An empty result is a message (for example "No document found for 'x'"), never an empty value.
- Invalid arguments (blank values, unknown ids, a method expected, paths outside the base directory) throw `ToolExecutionException` with a readable message; a problem with a file in `IndexFile` is `FAILED: reason`, not an exception.
- Calls are resolved within a single file: `Neighbors` does not follow calls across files.
- `AddSummary` commits the index; `IndexFile` does not, the application's next `reindex` brings it in line.

**Required Environment Access:** `IndexerTools` declares via `@ToolResources` the system properties read by Lucene and JavaParser (no environment variable, no JVM operation); see the annotation for the list.

**Example:**
```java
import java.nio.file.Path;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import ste.uzzo.kb.indexer.analysis.IndexAnalyzers;
import ste.uzzo.kb.indexer.embedding.LangChain4jEmbeddingGenerator;
import ste.uzzo.kb.indexer.pipeline.IndexDirectories;
import ste.uzzo.kb.indexer.pipeline.RepositoryIndexer;
import ste.uzzo.kb.indexer.pipeline.RepositoryWatcher;
import ste.uzzo.kb.indexer.similarity.IndexSimilarities;
import ste.uzzo.kb.indexer.section.KbSectionSplitter;
import ste.uzzo.kb.indexer.symbol.SymbolExtractor;

Path repo = Path.of("/project");

IndexWriterConfig config = new IndexWriterConfig(IndexAnalyzers.perField());
config.setSimilarity(IndexSimilarities.perField());

// the application opens the index and closes it when done
try (IndexWriter writer = new IndexWriter(IndexDirectories.open(repo.resolve(".uzzo-index")), config);
     RepositoryIndexer indexer = new RepositoryIndexer(writer, new SymbolExtractor(), new KbSectionSplitter())) {

    indexer.reindex(repo);  // first indexing; later calls only touch what changed

    // optional: pick up the changes made outside the tools
    try (RepositoryWatcher watcher = new RepositoryWatcher(indexer, List.of(repo), Duration.ofMillis(500))) {
        watcher.start();

        IndexerTools tools = new IndexerTools(repo, indexer, writer, new LangChain4jEmbeddingGenerator());
        String hits = tools.search("how are refunds handled", 5);
        // ... register the tools with the agent ...
    }
}
```

When the shaded `-all` jar is used, Lucene's `META-INF/services` files are merged by the build; the integration test `ShadedJarIT` (run by `mvn verify`) checks it.

### MavenTools

> **Note for integrators: broad access.** Running Maven means running
> arbitrary code: plugins, build extensions, tests and anything they start.
> A sandbox is unlikely to restrict a Maven build usefully, so if your
> application runs tools in a sandbox, consider whether to relax its
> constraints for this tool's calls (process execution, file system,
> network, environment) and make the user aware of it. The tool is
> `@ToolPolicy(INTERACTIVE)`: we suggest asking the user for a grant (for
> example once per session) before running it, and logging each invocation
> with its arguments.

Runs Maven in the base directory with the arguments given by the AI. It uses
the project Maven wrapper (`mvnw`) if present, otherwise `mvn` from the
`PATH`. Arguments are passed as is, without a shell (no expansion, `;`, `&&`,
pipes or redirection); goals and arguments are not restricted. The call waits
until Maven ends (no timeout).

**Tool:** `Maven`
```java
@Tool(name = "Maven", value = "Run Maven in the project directory with the given arguments ...")
@ToolPolicy(INTERACTIVE)
MavenResult mvn(@P(value = "Maven arguments: goals, phases, options and properties", required = false) List<String> arguments)
```

**Returns:** `MavenResult` with `stdout`, `stderr` and `exitCode` (non-zero
if the build fails). If Maven cannot be found, the exit code is `127` and
`stderr` explains why.

**Required Environment Access:**

| Type | Names |
|------|-------|
| JVM operations | `processes` (starting the Maven child process) |
| Environment Variables | `PATH` (to find `mvn`) |

What the build itself does is not declared; see the note above.

**Example:**
```java
MavenTools maven = new MavenTools(Path.of("/project"));
// INTERACTIVE: the host application should ask the user for a grant first
MavenResult r = maven.mvn(List.of("clean", "test", "-Dtest=FooTest"));
```

### UtilTools

| Tool | Policy | Description |
|------|--------|-------------|
| `echo` | READONLY | Echo the given message back as return value |

### InputTool

| Tool | Policy | Description |
|------|--------|-------------|
| `input` | (none) | Prompt the user for input and return the entered value |

## License

This project is licensed under the Apache License, Version 2.0. See the
[LICENSE](LICENSE) file for details.