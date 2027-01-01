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
- **MavenTools**: `Maven` tool (see "Maven tool" below)

These tools require specific environment variables and system properties to function, declared via `@ToolResources`. The server's `tool-grants.json` must grant access to these for the uzzo-llm tool classes.

### Maven tool
The `Maven` tool of uzzo-llm (`MavenTools`, `@ToolPolicy(INTERACTIVE)`, `uzz/library/uzzo-llm/README.md`, section MavenTools) runs Maven in the agent's base directory with the arguments given by the AI: the project wrapper `mvnw` if present, otherwise `mvn` from `PATH`; arguments are passed as is, without a shell; goals and arguments are not restricted; the call waits until Maven ends (no timeout) and returns `stdout`, `stderr` and `exitCode` (`127` when Maven cannot be found).

> **WARNING: accepted risk.** Maven runs arbitrary code (plugins, extensions, tests and anything they start) in a child process. The `SecurityManager` only sees the JVM of the server, so the child process is **not sandboxed at all**: it can read, change and delete any file, open any network connection and start any process the operating-system user of the server can. Granting `process:e:mvn` therefore removes, for that session, every protection the sandbox gives against what the build does. This is accepted for now; isolating the build is a future enhancement.

Decisions:
- **Two locks, both required**: the grants file must list the capability for `MavenTools` (`"jvm": { "e": ["processes"] }` and `varenv` `r` for `PATH`), and the person must grant `process:e:mvn`. Either missing means the tool is denied.
- **Grant `process:e:mvn`**: requested by the agent in its grants list at registration (tool and `POST /uzzo/register`), like the other grants (`resource:mode:target`, resource `process`, mode `e` for execute, target `mvn`). It allows tool code to start only the Maven executable of the call (the project's `mvnw` in the base directory, or `mvn` found on `PATH`), nothing else.
- **Like every other grant** (`server/US-000058`, which replaces the session-only choice of `server/US-000053`): in the dialog the grant offers the same choices as the others (*Don't Allow*, *Ask me every time*, *This session*, the durations) and follows the Default section; with *Ask me every time* the person is asked at each call that starts Maven (`sandbox/US-000034`), and an expired timed grant is asked again (`sandbox/US-000046`). It is shown with the dialog text "Run Maven builds in the project" and the warning "Maven runs plugins and tests outside the sandbox: they can do anything your user can do on this computer." Without a display it is denied.
- **`jvm` operations**: this scope adds `processes` to the `jvm` resource of the grants file (the full list of `jvm` operations is in `uzz/stories/scope.md`, "Grants catalogue"); a name not in the catalogue, `accessUserInformation` included (a person's grant, `userinfo:r:/`, `uzz/stories/sandbox/scope.md`), is refused when the file is read. `processes` is the only one that also needs a person's grant (`process:e:mvn`); the others come from the file alone. Process execution stays never granted for every tool not listed with it, and for a listed tool in a session without the grant.
- **What the build gets**: the full environment of the server, no timeout, no restriction on goals, as uzzo-llm does it.
- **Log**: every call of `Maven` logs a WARN line, before Maven starts, with the agent name and id, the session id, the base directory and the arguments, saying that the build runs outside the sandbox; the outcome is logged as for every tool (`server/US-000020`). A denied call is logged with its reason (missing grant or grants-file entry).
- **Documentation**: the server `README.md` gets a section on the `Maven` tool with the same warning, the grants-file entry and the grant to request; `config/tool-grants.json` carries the entry with a comment repeating the warning.

### RPC wire log
Revises `server/US-000020`, whose note 3 keeps tool output out of the log and leaves open whether to log parameters. `US-000020` logs the outcome of a call at the tool layer; this feature logs at the transport layer what the server receives from the wire and what it puts on it, for every RPC activity and not only for tool calls: all the MCP messages (initialize, `tools/list`, `tools/call`, notifications, session `DELETE`) and the registration of an agent over HTTP (`transport/US-000030`), to see what a client asked and what it got back.
- **Switch**: a logger of its own, `ste.uzzo.mcp.server.rpc`, at DEBUG, off by default; switched on with `logging.level.ste.uzzo.mcp.server.rpc=DEBUG` in `config/application.properties`, independently of the stack traces of `ToolCallLogger`.
- **Entries**: one for each message received on the MCP endpoint or on the registration endpoint (HTTP method, session id, JSON-RPC body) and one for each message sent (HTTP status, session id, JSON-RPC body), including the messages streamed over SSE. A request and its response share the session id (`Mcp-Session-Id`) and the JSON-RPC id, which correlate them; a notification has no JSON-RPC id and no response.
- **Content**: the messages as they are on the wire, in both directions; nothing is truncated or masked. Control characters (line breaks included) are escaped so every entry is one line.
- **Failed or denied tool call**: the response logged is the one on the wire, the tool error of `transport/US-000007`; the stack trace stays in the separate DEBUG entry of `ToolCallLogger`.

### Default choice in the grant dialog
Revises `server/US-000033` (the choice of each grant of a request) and keeps `sandbox/US-000046` (the question of an expired grant) as it is for one grant. Goal: fewer clicks to answer a request, without ever allowing anything silently.
- **Default section**: on top of the list of grants, one choice with the same items as a grant card (*Don't Allow*, *Ask me every time*, *This session*, *For 5 minutes*, *For 30 minutes*, *For 1 hour*, *For 8 hours*, *For 24 hours*). *Ask me every time* is selected when the dialog opens.
- **Default checkbox**: each grant card has a checkbox *Default*, checked when the dialog opens. While it is checked the grant gets the choice of the Default section and the card's own choice cannot be changed.
- **Specific choice**: when the person unchecks *Default*, the card's own choice becomes available and shows the current default value; the person can then set any of the items. Checking *Default* again makes the grant follow the Default section again.
- **Answer**: on Grant, each grant with *Default* checked gets the decision of the Default section and each grant with it unchecked gets its own decision. Deny and closing the window refuse every grant, as today. Pressing Grant without changing anything gives every grant *Ask me every time*, as today.
- **Later changes of the default**: changing the Default section changes only the grants whose *Default* is checked; a grant that was unchecked keeps its own choice.
- **One grant**: a request with a single grant, and the question of an expired grant (`sandbox/US-000046`), show no Default section and no checkbox: the card has its own choice, as today.
- **No change outside the dialog**: the decisions are still one for each grant, so the answer of the approver, the registration tool, `POST /uzzo/register` and the sandbox do not change.

## In-Scope Capabilities
* **Distribution bundle — uzzo-llm tools JAR**:
  - [ ] Add uzzo-llm shaded JAR (classifier `all`, version 0.0.1-SNAPSHOT) as a Maven dependency with provided scope
  - [ ] Include the shaded JAR in the `bin.xml` assembly via dependencySet so it is placed in `tools/` in the distribution as `uzzo-llm-tools.jar`

* **Configuration — tool-grants.json for uzzo-llm tools**:
  - [ ] Update `src/main/dist/config/tool-grants.json` with grants for the uzzo-llm tool classes:
    - ShellTools: sysprops `r` for `line.separator`, `os.name`, `user.home`
    - GitTools: varenv `r` for `GIT_TRACE_PERFORMANCE`, `GIT_CONFIG_NOSYSTEM`, `XDG_CONFIG_HOME`, `PATH`, `HOME`, `HOMEDRIVE`, `HOMEPATH`, `HOMESHARE`, `GIT_HTTP_USER_AGENT`; sysprops `r` for `user.home`, `os.name`, `java.vendor`, `java.version`, `native.encoding`, `REVWALK_USE_PRIORITY_QUEUE`, `org.eclipse.jgit.util.sha1.implementation`, `org.eclipse.jgit.util.sha1.detectCollision`, `jgit.fs.debug`, `java.library.path`, `jgit.usecygpath`, `http.maxRedirects`, `https.protocols`; fs `r` for `~/.gitconfig`, `~/.config/git/`; fs `rw` for `~/.config/jgit/`, where JGit saves its filesystem timestamp measurements (sandbox/US-000043)
  - [ ] Verify the grants file is valid JSON with comments and loads at server startup

* **Maven tool**:
  - [ ] Ship `MavenTools` with the uzzo-llm tools jar and list it in `config/tool-grants.json` with `"jvm": { "e": ["processes"] }` and `varenv` `r` for `PATH`, with a warning comment
  - [ ] Accept `processes` as an operation of the `jvm` resource of the grants file, next to the existing ones; keep refusing names not in the grants catalogue
  - [ ] Add `process` to the resources named by the error for an unknown resource at registration
  - [ ] Update the grants-file documentation (README, `config/tool-grants.json` comments) to list the three `jvm` operations
  - [ ] Accept the grant `process:e:mvn` at registration (tool and `POST /uzzo/register`), and refuse other `process` targets and modes
  - [ ] Allow tool code to start the Maven executable (`mvnw` in the base directory or `mvn` on `PATH`) only when the session holds `process:e:mvn` and the grants file lists `processes` for the tool class; deny otherwise and log the reason
  - [ ] Show `process:e:mvn` in the grant dialog with its text and warning, offering only *Don't Allow* and *This session*, with no *Default* checkbox
  - [ ] Offer the same choices for `process:e:mvn` as for the other grants, with the *Default* checkbox, and keep the lifetime chosen (`server/US-000058`)
  - [ ] Ask the person at each call that starts Maven when `process:e:mvn` is *Ask me every time*, and ask to renew it when a timed grant has expired
  - [ ] Log a WARN line on every `Maven` call, before Maven starts, with agent, session, base directory and arguments, stating that the build runs outside the sandbox
  - [ ] Document the tool, the grant, the grants-file entry and the warning in `README.md`

* **RPC wire log**:
  - [ ] Log at DEBUG, on the logger `ste.uzzo.mcp.server.rpc`, every message received on the MCP endpoint and on the registration endpoint as it is (HTTP method, session id, JSON-RPC body)
  - [ ] Log at DEBUG every message sent on them, SSE events included, with the HTTP status and the session id, whatever its outcome (result, tool error, JSON-RPC error, refusal of an unknown session)
  - [ ] Escape control characters so that an entry is one line; never truncate or mask
  - [ ] Log nothing from this logger unless it is set to DEBUG, and never at INFO
  - [ ] Document the logger and how to switch it on in `config/application.properties` and the docs, with a warning that requests and responses can hold sensitive data
  - [ ] Revise note 3 of `server/US-000020` accordingly

* **Default choice in the grant dialog**:
  - [ ] Show a Default section on top of the grants of a request with two or more grants, with the same eight items as a grant card and *Ask me every time* selected
  - [ ] Show a checkbox *Default* on each grant card of such a request, checked when the dialog opens
  - [ ] While *Default* is checked, give the grant the choice of the Default section and do not let the card's own choice be changed
  - [ ] When *Default* is unchecked, enable the card's own choice with the current default value selected
  - [ ] On Grant, answer the Default section's decision for the checked grants and each card's own decision for the unchecked ones
  - [ ] Keep Deny and closing the window as refusing every grant, and keep Grant without changes as *Ask me every time* for every grant
  - [ ] Show no Default section and no checkbox for a request with one grant and for the question of an expired grant
  - [ ] Revise `server/US-000033` and its notes accordingly; check `sandbox/US-000046` still holds for one grant

## Out-of-Scope / Future Enhancements
* **Sandboxing the Maven build**: containers, OS-level isolation, a separate user, a cleaned environment, a timeout or blocked goals/plugins are not provided; the build runs with the server user's rights (accepted risk)
* **Other executables**: `process` grants for anything but `mvn`, and running Maven without the grant
* **Streaming Maven output while it runs** or cancelling a running build
* **Masking or truncating messages**: they are logged as they are for now; redaction and a size limit are a later decision
* **Correlation with the tool-layer entries**: the entries of `server/US-000020` and of the wire log are not linked by an id for now
* **Separate log file, rotation or retention for the wire log**: it goes wherever the server log goes
* **Structured (JSON) log format and log shipping**
* **shell-tools.jar implementation**: The existing `shell-tools.jar` (using unix4j) is a separate tool set from uzzo-llm's ShellTools; its assembly and implementation remain in the tools domain scope
* **FileSystemTools grants**: No environment or system property grants are required for FileSystemTools (they operate on Path within the granted filesystem directories)
* **UtilTools / InputTool grants**: No environment or system property grants are required
* **GitTools remote operations**: The grants cover the environment/system properties; actual remote Git operations (fetch, pull, push) also require network grants (`https:r:/`) which are requested by agents at registration time, not configured in tool-grants.json
* **Reloading tool-grants.json at runtime**: The file is read once at startup; reloading is out of scope
* **Wildcard grants**: Not supported; each name must be listed explicitly
* **Remembering choices**: the default and the specific choices are not kept between requests or sessions; every dialog starts with *Ask me every time*
* **Defaults by kind of grant** (files, web, user info): one default for the whole request
* **Other shortcuts** (an "apply to all" button, keyboard shortcuts, a remembered answer for an agent): not now
* **Changes to the answer or to the sandbox**: lifetimes, limits (24 hours at most) and the registration result are not touched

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
  - Dialog stories: `uzz/stories/server/US-000033/US-000033.md`, `uzz/stories/sandbox/US-000046/US-000046.md`

### Keywords
* logging
* tool-call
* wire
* json-rpc
* mcp
* audit
* scope
* server
* distribution
* assembly
* uzzo-llm
* tool-grants
* tool-jar
* maven-assembly
* default-grant
* grant-dialog
* approval
* maven
* maven-tools
* process-execution
* process-grant
* accepted-risk
