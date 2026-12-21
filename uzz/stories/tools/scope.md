# Project Name: UzzoMCP Server — domain "tools"
**Version:** 0.0.0-SNAPSHOT

## Overall Description
The tools domain covers how tools are packaged, discovered, created for each session and configured, and the tools the server provides out of the box. Sandboxing, grants, sessions and the call context belong to the main scope (`uzz/stories/scope.md`); this scope only says what a tool needs from them. The section "Tool threading model" of the main scope applies to every tool.

### How tools work
**Packaging, discovery and instances.** Tools are packaged as jars dropped in a tools directory (default `./tools`), outside the server's own classpath, which is how the policy identifies them. A tool is a class with methods annotated as LangChain4j tools (`@Tool`); the server scans the jars at startup, discovers these classes and registers their tools through Spring AI MCP. Each session gets its own instance of every tool, and each tool class its own `ToolClassLoader`, so tool state never crosses sessions or tools (`tools/US-000037`).

**Parameters.** Parameters of a `@Tool` method are exposed in the tool's MCP input schema and filled from the call arguments. Supported types are `String`, `char`, booleans, integral and floating-point primitives and wrappers, `BigInteger` and `BigDecimal`, and `List<T>` of any of those (an `array` schema with typed `items`, as used by `GitAdd`). Parameter names come from Java parameter metadata or `@P(name = ...)`; `@P` also supplies descriptions and whether a parameter is required. Unsupported types or invalid parameter metadata cause that tool to be skipped with a warning. Missing required or invalid call arguments return a tool error.

**Configuration.** A tool reads its configuration through the server's `DotEnv`: a subclass of the `DefaultDotEnv` base class of `lazyjava-core` (interface and base class scoped in lazy-java, `lazyjava-core/uzz/stories/dotenv/scope.md`). The server's subclass configures and enforces the prefix `uzzo.tools`; the server creates the instance once at startup and hands it to a tool through its constructor (a tool class with a constructor that takes a `DotEnv`): whatever name a tool asks for is looked for under that prefix and never outside it, so `get("api_key")` finds, in this order, `-Duzzo.tools.api_key`, the file named by `-Dlazyjava.dotenv`, the environment variable `UZZO_TOOLS_API_KEY`, `./.env` and `config/.env`; the first source that has the name wins. The subclass reads on behalf of the server, so a tool uses the instance without restrictions on its side while it has direct access only to the properties and variables that the grants file lists for it (main scope, "Tool grants file"). The instance is read only. Files are read once at startup. A default file that does not exist is ignored; a `-Dlazyjava.dotenv` file that does not exist stops the server with an error.

The per-session DotEnv also exposes server-managed values in the reserved `uzzo.dirs` namespace: `uzzo.dirs.project` is the registered project base directory, and `uzzo.dirs.tmp` is the session temporary directory. These values do not come from user configuration sources.

**Session temporary directory.** A tool sometimes needs a place to write and read back that no agent has to grant. The server gives each session a temporary directory that is part of what a tool of that session is always allowed to read and write, and removes it, with its files, when the session ends. This is a new element of what is "always allowed" in the main scope. Tools get its path from `uzzo.dirs.tmp` in their `DotEnv`.

### Tools provided out of the box
| Tool | Delivered in | What it does |
|------|--------------|--------------|
| Agent registration | the server itself (not a tool jar) | An agent registers its name, id and the grants it requests |
| `GetPublicAddress` | `tools/demo-tools.jar` | Reads the public IP address from an external URL; exists to prove that the policy blocks the network |
| `Shell` | `tools/shell-tools.jar` | Runs a pipeline of Unix text commands, read-only |

All of them, except the registration tool, are ordinary tools: restricted by the sandbox, created per session, discovered through `@Tool`. The final package ships `demo-tools.jar` and `shell-tools.jar` in `tools/` next to the server; both are separate Maven Assembly outputs of the same module, like the client library.

#### Agent registration
A tool of the server, not of a jar, so it is not restricted by the sandbox. The agent gives its name, id, the base directory of its project and the grants it requests, each written as `resource:mode:target` (e.g. `fs:rw:/home/ste/projects/viber`, `https:r:/`); the call returns which grants were accepted and which denied. Grants and the dialog are described in the main scope.

#### GetPublicAddress
The first tool of the server. It reads the public IP address from an external internet URL. Tools have no network access in v1, so it exists to prove that the policy blocks it; it is the demonstration of the sandbox, not a useful tool. It is delivered in a separate `demo-tools.jar`.

#### `Shell`
One MCP tool, `Shell`, takes a single `String` parameter, a command line, and returns stdout, stderr and an exit code. It is built as its own jar, `tools/shell-tools.jar`, with unix4j bundled (the tools directory is outside the server's classpath, like `demo-tools.jar`). It is restricted by the sandbox like any other tool and performs no path checks of its own: sandbox and grants are the only enforcement.

*Engine.* Commands are provided by tools4j/unix4j (MIT licence, Maven Central, `org.unix4j:unix4j-command:0.6`). unix4j is a Java library with a fluent API, not a shell, so the tool adds a thin layer that turns the expression into a unix4j chain. java-bash-shell was considered and dropped because it carries no licence.

*Commands.* `cat`, `cd`, `cut`, `echo`, `find`, `grep`, `head`, `ls`, `sed`, `sort`, `tail`, `uniq`, `wc` and `xargs`, with the options unix4j supports, in the usual Unix spelling. An unknown command or an invalid option is reported on stderr with a non-zero exit code.

*Expression syntax (decision).* A pipe-only string such as `cat a.txt | grep -i foo | sort | uniq`. Arguments may be single or double quoted. There is no other shell syntax in this version: `;`, `&&`, `||`, `>`, `>>`, `<`, `$()` and backticks are reported on stderr with a non-zero exit code.

*Working directory (decision).* The working directory starts at the base directory of the agent's project, persists across calls within the session, and is changed by `cd`. Reaching anything in it still needs a grant.

*Results and failures (decision).* Every call returns stdout, stderr and an exit code: 0 on success, non-zero on failure. Unknown commands, unsupported syntax, invalid options and sandbox denials are reported as text on stderr with a non-zero exit code, never as a protocol error. Every call is logged under the server-wide tool-call logging rule (`server/US-000020`).

*Output limit (decision).* Output returned to the client is truncated at 2 KB (2048 bytes, never cutting a UTF-8 character). When the output exceeds the limit, the complete output is saved in a file of the session temporary directory and the result ends with a notice giving the file path and the total size. The client can read the file back with the `Shell` tool itself (`cat`, `head`, `tail`). Output is streamed to the file once the limit is exceeded, never held in memory in full. There is no timeout in this version.

*Read-only.* `cp`, `mv`, `rm`, `tee` and redirection stay in scope for later investigation; until then, the server provides no tool that modifies files.

*Risk.* unix4j must run under the sandbox, where tool code has no reflection and no system property access unless the grants file lists it. This is verified first, as a spike, before the rest is built.

## In-Scope Capabilities
* **How tools work**:
  - [ ] Tool jars loaded at startup from the tools directory (default `./tools`), discovered through `@Tool` and registered through Spring AI MCP
  - [ ] Tools may have parameters, exposed in the MCP input schema; invalid arguments reported as a tool error
  - [ ] Each session gets its own instance of every tool, created with the agent's base directory, and its own `ToolClassLoader` per tool class (see Tool threading model)
  - [ ] Server-side registry of sessions (agent, grants, tool instances, class loaders, last use), removed when the session ends or expires
  - [ ] Tool configuration through the server's `DotEnv` under the prefix `uzzo.tools`
  - [ ] Session temporary directory, always allowed to the tools of the session for reading and writing, removed when the session ends
* **Tools provided out of the box**:
  - [ ] Agent registration tool of the server
  - [ ] `GetPublicAddress` demo tool in `tools/demo-tools.jar`, whose network access the policy must block
  - [ ] `Shell` tool in `tools/shell-tools.jar`: a read-only pipeline of unix4j commands, with clear errors for anything else, output truncated at 2 KB with the full output in the session temporary directory, and a spike on unix4j under the sandbox first
  - [ ] Final package with `demo-tools.jar` and `shell-tools.jar` in `tools/`

## Out-of-Scope / Future Enhancements
* Logging configuration from tools: tools can create loggers and log (`java.util.logging`, configured by the server; see `sandbox/US-000021` notes), but cannot configure logging; writing logs to a directory opened to tools is to be scoped once we have settled how resources are opened to tools
* A `uzzo-tools-unit` jar for tool developers (parked): the `DotEnv` (from `lazyjava-core`) interface or a dummy of it, to unit-test tools and to specify what a tool may use; to be scoped later
* Adding, removing or reloading tool jars while the server runs (a restart picks up changes)
* **`Shell` tool: file mutation and redirection** (kept for later investigation): `cp`, `mv`, `rm`, `tee`, and `>` / `>>` redirection. They need read-write grants handled in the `Shell` tool and are not provided by unix4j.
* `Shell` tool: `paste`, `exit`, and any other command not listed above
* `Shell` tool: other shell syntax (`;`, `&&`, `||`, `<`, command substitution, globbing, variables, environment expansion, script files)
* `Shell` tool: running `java`, `mvn` or any external process, in the same JVM or in a spawned one
* `Shell` tool: one MCP tool per command, structured (JSON) pipeline input, interactive input from the client (stdin), output paging beyond reading the saved file with the `Shell` tool
* `Shell` tool: timeout or interruption of running pipelines
* `Shell` tool: own path checks (the sandbox is the only enforcement)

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
* out-of-the-box-tools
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
