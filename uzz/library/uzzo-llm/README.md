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
indicating whether they are `READONLY` or `READWRITE`. Tools that take a base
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

**Example:**
```java
import java.nio.file.Path;

GitTools git = new GitTools(Path.of("/project"));
git.add(List.of("src/Main.java"));
git.commit("Update main class");
git.push("origin", "main", false);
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