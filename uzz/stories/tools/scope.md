# Project Name: UzzoMCP Server — domain "tools"
**Version:** 0.0.0-SNAPSHOT

## Overall Description
The tools domain covers how tools are packaged, discovered, created for each session and configured, and the tools the server ships: the `GetPublicAddress` demo, the file system tools and the `shell` tool. Sandboxing, grants, sessions and the call context belong to the main scope (`uzz/stories/scope.md`); this scope only says what a tool needs from them. The section "Tool threading model" of the main scope applies to every tool.

**Packaging, discovery and instances.** Registers and exposes simple file system MCP tools through Spring AI MCP. Tools are packaged as jars dropped in a tools directory (default `./tools`), outside the server's own classpath, which is how the policy identifies them. A tool is a class with methods annotated as LangChain4j tools (`@Tool`); the server scans the jars at startup, discovers these classes and registers their tools through Spring AI MCP. The file system tools provided out of the box (implementation to be provided by the user as such a jar) are not read-only by design: what they may do is limited only by the security policy. The first tool is `GetPublicAddress`, which reads the public IP address from an external internet URL; since tools have no network access in v1, it exists to prove that the policy blocks it. It is delivered in a separate `demo-tools.jar`, built with the Maven Assembly plugin and shipped as `tools/demo-tools.jar` in the final package.

**Configuration.** A tool reads its configuration through the server's `DotEnv`: a subclass of the `DefaultDotEnv` base class of `lazyjava-core` (interface and base class scoped in lazy-java, `lazyjava-core/uzz/stories/dotenv/scope.md`). The server's subclass configures and enforces the prefix `uzzo.tools`; the server creates the instance once at startup and hands it to a tool through its constructor (a tool class with a constructor that takes a `DotEnv`): whatever name a tool asks for is looked for under that prefix and never outside it, so `get("api_key")` finds, in this order, `-Duzzo.tools.api_key`, the file named by `-Dlazyjava.dotenv`, the environment variable `UZZO_TOOLS_API_KEY`, `./.env` and `config/.env`; the first source that has the name wins. The subclass reads on behalf of the server, so a tool uses the instance without restrictions on its side while it has no direct access to properties or the environment. The instance is read only. Files are read once at startup. A default file that does not exist is ignored; a `-Dlazyjava.dotenv` file that does not exist stops the server with an error.

**The `shell` tool.** One MCP tool, `shell`, takes a single `String` parameter, a command line, and returns stdout, stderr and an exit code. It is built as its own jar, `tools/shell-tools.jar`, a separate Maven Assembly output of the same module with unix4j bundled (the tools directory is outside the server's classpath, like `demo-tools.jar`). It is loaded through a `ToolClassLoader`, discovered through `@Tool` and therefore restricted by the sandbox like any other tool. The shell performs no path checks of its own: sandbox and grants are the only enforcement.

*Engine.* Commands are provided by tools4j/unix4j (MIT licence, Maven Central, `org.unix4j:unix4j-command:0.6`). unix4j is a Java library with a fluent API, not a shell, so the tool adds a thin layer that turns the expression into a unix4j chain. java-bash-shell was considered and dropped because it carries no licence.

*Expression syntax (decision).* A pipe-only string such as `cat a.txt | grep -i foo | sort | uniq`. Arguments may be single or double quoted. There is no other shell syntax in this version.

*Working directory (decision).* Each session has its own instance of the tool (see above). The working directory starts at the base directory of the agent's project, persists across calls within the session, and is changed by `cd`. Reaching anything in it still needs a grant.

*Results and failures (decision).* Every call returns stdout, stderr and an exit code: 0 on success, non-zero on failure. Unknown commands, unsupported syntax, invalid options and sandbox denials are reported as text on stderr with a non-zero exit code, never as a protocol error. Every call is logged under the server-wide tool-call logging rule (`server/US-000020`).

*Output limit (decision).* Output returned to the client is truncated at 2 KB (2048 bytes, never cutting a UTF-8 character). When the output exceeds the limit, the complete output is saved in a temporary file of the session and the result ends with a notice giving the file path and the total size. The client can read the file back with the shell itself (`cat`, `head`, `tail`). Output is streamed to the file once the limit is exceeded, never held in memory in full. There is no timeout in this version.

*Session temporary directory.* The saved output needs a place the tool may write to and read from without a grant requested by the agent. The server gives each session a temporary directory that is part of what a tool of that session is always allowed to read and write, and removes it, with its files, when the session ends. This is a new element of what is "always allowed" in the main scope. How the tool learns the directory (a constructor argument or `DotEnv`) is decided in the story.

*Relation to the file system tools.* The file system tools are the way to modify files. The shell is read-only in this version; `cp`, `mv`, `rm`, `tee` and redirection stay in scope for later investigation.

## In-Scope Capabilities
* **Tool jars and discovery**:
  - [ ] Tool jars loaded at startup from the tools directory (default `./tools`, overridable by configuration)
  - [ ] Tool discovery by scanning the jars for classes with LangChain4j `@Tool`-annotated methods, registered through Spring AI MCP
  - [ ] Tool registration and invocation wired through Spring AI MCP
  - [ ] Tools may have parameters: the parameters of a `@Tool` method are exposed in the tool's MCP input schema and filled from the arguments of the call; missing or invalid arguments are reported as a tool error
* **Sessions**:
  - [ ] Each session gets its own instance of every tool, created with the base directory given when the agent registered
  - [ ] Each session gets its own `ToolClassLoader` per tool jar, created when the session first uses tools and closed when it ends: tool classes, statics, pools and threads never cross sessions (see Tool threading model)
  - [ ] Server-side registry of sessions (agent, grants, tool instances, class loaders, last use) removed when the session ends or expires
  - [ ] The session temporary directory is created for each session, always allowed to its tools for reading and writing, and removed when the session ends
* **Registration**:
  - [ ] Tool of the server (not a tool jar) to register an agent: name, id and the requested grants (`resource:mode:target`, e.g. `fs:rw:/home/ste/projects/viber`, `https:r:/`); the call returns which grants were accepted and which denied
* **Configuration**:
  - [ ] `DotEnv` for tools: the server extends the `lazyjava-core` `DefaultDotEnv` to configure and enforce the prefix `uzzo.tools` (property, `-Dlazyjava.dotenv` file, environment, `./.env`, `config/.env`); the interface and base class live in lazy-java and the server depends on a released `lazyjava-core`
* **Manual validation**:
  - [ ] Manual-validation aids: a collection of `curl` scripts in `scripts/` (open a session, list tools, call a tool, full roundtrip)
* **Provided tools**:
  - [ ] Simple file system tools provided out of the box (user-provided implementation, delivered as a tool jar), including ones that modify files, restricted only by the security policy
  - [ ] `GetPublicAddress` tool (user-provided implementation, delivered as a tool jar) that reads the public IP address from an external internet URL and whose network access must be blocked by the policy
  - [ ] Final package built with the Maven Assembly plugin, shipping `tools/demo-tools.jar` (a separate jar holding the `GetPublicAddress` demo tool) next to the server
* **`shell` tool: packaging**:
  - [ ] `shell` tool with a single `String` parameter (the command line), delivered as `tools/shell-tools.jar` (separate Maven Assembly output of the same module, unix4j bundled) and discovered through `@Tool`
  - [ ] Runs restricted by the sandbox, with no permission beyond the grants of the session and its temporary directory
  - [ ] unix4j runs under the sandbox without reflection or system property access for tool code (to be verified first, as a spike)
* **`shell` tool: expressions**:
  - [ ] Pipeline of commands separated by `|`
  - [ ] Single- and double-quoted arguments
  - [ ] Clear stderr message and non-zero exit code for unsupported syntax (`;`, `&&`, `||`, `>`, `>>`, `<`, `$()`, backticks)
* **`shell` tool: commands (as supported by unix4j)**:
  - [ ] `cat`, `cd`, `cut`, `echo`, `find`, `grep`, `head`, `ls`, `sed`, `sort`, `tail`, `uniq`, `wc`, `xargs`
  - [ ] Command options as supported by unix4j, in the usual Unix spelling
  - [ ] Unknown command or invalid option reported on stderr with non-zero exit code
* **`shell` tool: session and results**:
  - [ ] Working directory starts at the agent's base directory and persists across calls in the session
  - [ ] Result carries stdout, stderr and exit code
  - [ ] Output truncated at 2 KB with a notice (path, total size); full output saved in a file of the session temporary directory, readable by the shell
  - [ ] Every call logged with status and reason (`server/US-000020`)

## Out-of-Scope / Future Enhancements
* Logging from tools (parked): logging is configured in the server, which opens a given directory to the tools for it; to be scoped once we have settled how resources are opened to tools
* A `uzzo-tools-unit` jar for tool developers (parked): the `DotEnv` (from `lazyjava-core`) interface or a dummy of it, to unit-test tools and to specify what a tool may use; to be scoped later
* Adding, removing or reloading tool jars while the server runs (a restart picks up changes)
* **`shell` tool: file mutation and redirection** (kept for later investigation): `cp`, `mv`, `rm`, `tee`, and `>` / `>>` redirection. They need read-write grants handled in the shell and are not provided by unix4j.
* `shell` tool: `paste`, `exit`, and any other command not listed above
* `shell` tool: other shell syntax (`;`, `&&`, `||`, `<`, command substitution, globbing, variables, environment expansion, script files)
* `shell` tool: running `java`, `mvn` or any external process, in the same JVM or in a spawned one
* `shell` tool: one MCP tool per command, structured (JSON) pipeline input, interactive input from the client (stdin), output paging beyond reading the saved file with the shell
* `shell` tool: timeout or interruption of running pipelines
* `shell` tool: own path checks (the sandbox is the only enforcement)

## Technical Context & Infrastructure
* **Development Toolchain**: Java 21 (LTS), Maven (jars built with the Maven Assembly plugin from the single module), LangChain4j `@Tool` annotation, tools4j/unix4j `unix4j-command` 0.6 (MIT) bundled in `tools/shell-tools.jar`
* **Target Systems/Platforms**: UzzoMCP server with its stack-based sandbox and session-scoped tool instances (see `uzz/stories/scope.md`)
* **Project Reference Docs**:
  - Main scope: `uzz/stories/scope.md`
  - Project Overview: `uzz/project/overview.md`
  - Coding Standard: `uzz/project/coding_standard.md`
  - Development Framework: `uzz/project/development_framework.md`

### Keywords
* scope
* tools
* tool-jar
* tool-discovery
* tool-class-loader
* dotenv
* demo-tools
* shell
* unix4j
* pipe
* output-limit
* temporary-directory
