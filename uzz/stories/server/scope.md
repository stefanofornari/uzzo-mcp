# Project Name: UzzoMCP Server — domain "server"
**Version:** 0.0.0-SNAPSHOT

## Overall Description
This scope covers the server distribution bundle produced by the Maven Assembly plugin. The bundle includes the executable server JAR, configuration files, launcher scripts, and the tools directory containing tool JARs. This domain scope extends the tools domain by adding the uzzo-llm shaded tool JAR to the distribution and configuring the tool grants file with the environment variables and system properties required by the uzzo-llm tools.

### Distribution bundle
The final package (tar.gz and directory) is built by the `bin.xml` assembly. It currently includes:
- The executable server JAR in `lib/`
- `demo-tools.jar` in `tools/` (built by `demo-tools.xml`)
- The client library JAR in `client/` (built by `client.xml`)
- Launcher scripts in `bin/`
- Configuration files in `config/` (including `tool-grants.json`)
- Log directory in `log/`
- Documentation in `docs/`

### uzzo-llm tools
The uzzo-llm library provides a shaded JAR (classifier `all`) that bundles all its dependencies (LangChain4j, Eclipse JGit, unix4j, etc.). It provides the following tool classes (all implementing `ste.llm.tools.Tool` and annotated with `@ToolPolicy`):
- **ShellTools**: `ExecuteShell` tool for Unix command pipelines
- **FileSystemTools**: `ReadFile`, `FindFile`, `RegexInFile`, `CreateFile`, `DeleteFile`, `ListFilesInDirectory`, `CreateDirectory`, `DeleteDirectory`
- **GitTools**: `GitStatus`, `GitDiff`, `GitLog`, `GitShow`, `GitBranchList`, `GitAdd`, `GitCommit`, `GitBranchCreate`, `GitCheckout`, `GitFetch`, `GitPull`, `GitPush`
- **UtilTools**: `echo` tool
- **InputTool**: `input` tool

These tools require specific environment variables and system properties to function, declared via `@ToolResources`. The server's `tool-grants.json` must grant access to these for the uzzo-llm tool classes.

## In-Scope Capabilities
* **Distribution bundle — uzzo-llm tools JAR**:
  - [ ] Add uzzo-llm shaded JAR (classifier `all`, version 0.0.1-SNAPSHOT) as a Maven dependency with provided scope
  - [ ] Include the shaded JAR in the `bin.xml` assembly via dependencySet so it is placed in `tools/` in the distribution as `uzzo-llm-tools.jar`

* **Configuration — tool-grants.json for uzzo-llm tools**:
  - [ ] Update `src/main/dist/config/tool-grants.json` with grants for the uzzo-llm tool classes:
    - ShellTools: sysprops `r` for `line.separator`, `os.name`, `user.home`
    - GitTools: varenv `r` for `GIT_TRACE_PERFORMANCE`, `GIT_CONFIG_NOSYSTEM`, `XDG_CONFIG_HOME`, `PATH`, `HOME`, `HOMEDRIVE`, `HOMEPATH`, `HOMESHARE`, `GIT_HTTP_USER_AGENT`; sysprops `r` for `user.home`, `os.name`, `java.vendor`, `java.version`, `native.encoding`, `REVWALK_USE_PRIORITY_QUEUE`, `org.eclipse.jgit.util.sha1.implementation`, `org.eclipse.jgit.util.sha1.detectCollision`, `jgit.fs.debug`, `java.library.path`, `jgit.usecygpath`, `http.maxRedirects`, `https.protocols`; fs `r` for `~/.gitconfig`, `~/.config/git/`; fs `rw` for `~/.config/jgit/`, where JGit saves its filesystem timestamp measurements (sandbox/US-000043)
  - [ ] Verify the grants file is valid JSON with comments and loads at server startup

## Out-of-Scope / Future Enhancements
* **shell-tools.jar implementation**: The existing `shell-tools.jar` (using unix4j) is a separate tool set from uzzo-llm's ShellTools; its assembly and implementation remain in the tools domain scope
* **FileSystemTools grants**: No environment or system property grants are required for FileSystemTools (they operate on Path within the granted filesystem directories)
* **UtilTools / InputTool grants**: No environment or system property grants are required
* **GitTools remote operations**: The grants cover the environment/system properties; actual remote Git operations (fetch, pull, push) also require network grants (`https:r:/`) which are requested by agents at registration time, not configured in tool-grants.json
* **Reloading tool-grants.json at runtime**: The file is read once at startup; reloading is out of scope
* **Wildcard grants**: Not supported; each name must be listed explicitly

## Technical Context & Infrastructure
* **Development Toolchain**: Java 21 (LTS) + Maven + Spring Boot 4.2 + Spring AI 2.1 + Maven Assembly plugin + LangChain4j + Eclipse JGit + unix4j (all bundled in uzzo-llm shaded JAR)
* **Target Systems/Platforms**: Standalone JVM 21 server (`-Djava.security.manager=allow`)
* **Project Reference Docs**:
  - Main scope: `uzz/stories/scope.md`
  - Tools domain scope: `uzz/stories/tools/scope.md`
  - Project Overview: `uzz/project/overview.md`
  - Coding Standard: `uzz/project/coding_standard.md`
  - Development Framework: `uzz/project/development_framework.md`
  - uzzo-llm requirements: `uzz/library/uzzo-llm/README.md`

### Keywords
* scope
* server
* distribution
* assembly
* uzzo-llm
* tool-grants
* tool-jar
* maven-assembly