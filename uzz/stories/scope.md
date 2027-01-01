# Project Name: UzzoMCP Server
**Version:** 0.0.0-SNAPSHOT

## Overall Description
A standalone Java 21 MCP (Model Context Protocol) server built with Spring Boot, Spring AI MCP, and Maven. The server exposes MCP tools over Streamable HTTP (no `stdio` or custom raw socket transport) and executes tools under a custom JVM `SecurityManager` to enforce strict resource access boundaries.

Functional domains:
- **Distribution Bundle (server)**: The final package built by the Maven Assembly plugin, including the executable server JAR, configuration, launcher scripts, and the `tools/` directory with tool JARs. Detail in `uzz/stories/server/scope.md`.
- **Transport & MCP Protocol**: Exposes the MCP server endpoint over Streamable HTTP using Spring AI MCP (for clients such as LangChain4j `StreamableHttpMcpTransport`), using default Spring address binding with no HTTP authentication in v1. The port is Spring's `server.port` (so `--server.port=NNNN` on the command line); when none is given, the server asks the OS for a free port (port 0) and logs the port it actually got. Whatever port is in use, explicit or random, is advertised on the local network over UDP with mDNS/DNS-SD (service type `_mcp._tcp.local.`; SRV carries host and port, TXT carries the endpoint `path` and the server `version`), so that clients can connect automatically. The advertiser is server code (unrestricted by the sandbox), announces at startup, answers client queries, and withdraws the announcement (goodbye) at shutdown; if it cannot start (e.g. no multicast-capable interface), the server still starts and logs a warning. A tool failure, including a policy denial, is reported to the client as an MCP tool error (never as a transport error and never with a stack trace).
- **Security & Sandboxing**: The application installs a custom `SecurityManager` as early as possible at startup, before the Spring context is created; `-Djava.security.manager=allow` only permits that installation. Enforcement is based on the code source: the policy is a pass-through (effectively unrestricted) for every class that is part of the server, and the rules apply only to classes loaded from the tools directory (`ProtectionDomain`/code source), whenever such a class is on the call stack. Server, Spring and JDK code are therefore transparent, so the server itself can still listen on its socket, read its own files and exit; no per-thread marking is used. For tool code, filesystem access, network connections and other resources are denied unless an active grant covers them (see below), and the filesystem is confined to the granted directories, blocking path traversal and links (symlinks/junctions) that resolve outside them. Denied operations are reported as tool errors and logged server-side with their reason (see `server/US-000020`). Tool code is denied everything by default: only what is explicitly granted is allowed. Never granted: network listeners and accepted connections, process execution (except the Maven executable for the `Maven` tool, see `uzz/stories/server/scope.md`), JVM exit, reflection beyond the JDK's own, class loader creation and access to other class loaders (`getClassLoader`, `setContextClassLoader`), native libraries (`loadLibrary.*`), Unix domain sockets, JMX management, logging control, standard stream redirection, thread control, and access to system properties and environment variables other than those the grants file lists for the tool (see "Tool grants file" below). No tool ever reaches the server's installation folder. A tool reads its configuration through the server's `DotEnv` (see "Tool configuration (DotEnv)" below).

Grants: what a tool may touch outside what is always allowed is opened by grants. A grant is a resource and, for the filesystem, a mode: a directory (everything under it) read-only (`r`) or read-write (`rw`); for the internet, the hosts it may connect to. Grants are requested on behalf of an agent (an MCP client working on a project) and are valid only once accepted. An agent registers through a tool of the server, or without the model through an HTTP request of its client (`POST /uzzo/register` in the MCP session it already has, which the client library wraps), giving its name (e.g. `UzzoCoder`), its id (e.g. `7a84b3ea-eddb-11f1-ae82-976b6c1f3868`), the base directory of its project and the grants it requests, each written as `resource:mode:target` (e.g. `fs:rw:/home/ste/projects/viber`, `https:r:/`). The server shows a desktop dialog (Swing with the FlatLaf look and feel) that names the agent and lists the requested grants, and the person decides each grant on its own (not at all, ask every time, for the session, or for a given amount of time); without a display the request is denied, and a request waits for the answer without a time limit for now. Registering again in the same session replaces the previous registration and asks the person again. Filesystem grants use `fs` with the modes `r` and `rw` (every grant spells read-only `r`); the lookup of the user and group that own files (`RuntimePermission accessUserInformation`, which JGit needs in `GitInit`) is the grant `userinfo:r:/`, requested by the agent in the grants list and decided by the person like the others, with the dialog text "Look up the user and group that own files" and the warning "The tool can learn the names of the users and groups that own files. It does not give access to the files.", scoped in `uzz/stories/sandbox/scope.md`; for the internet only `http` and `https` are supported for now, and restricting what they can reach (hosts, URLs) will be found later. An unattended way to accept grants will be scoped later. Every grant has a limited lifetime and never lasts forever, chosen by the person for each grant in the dialog (the request does not carry a lifetime): `ASK` (ask every time, the default of the dialog), `SESSION` (until the session of the agent ends) or `DURATION` (a given amount of time, for example 10 minutes, at most 24 hours). With `ASK` the grant is kept for the session but never allows anything by itself: the first time a tool call uses it, the server shows a dialog that names the agent, the tool and what the tool wants, and the person allows or denies it for that call; the answer is remembered until the call ends, so a tool that uses the grant many times in one call is asked once, and the next call asks again. This replaces the former `CALL` lifetime, which was bound to the first call that used the grant. Asking at the time of use is possible only when the operation is checked with the call context (see below): operations checked on threads that have no call context, like the redirects of `HttpClient`, are denied, not asked. A dialog of this kind waits for the answer without a time limit for now, like registration; without a display, or when it cannot be shown, or if the waiting thread is interrupted, the operation is denied and a WARN line is logged. A session of an agent is the MCP session in which the agent registered: registration binds the session to the agent id, grants belong to that session, and a tool call from a session that has not registered has no grants. There is no explicit enforcement of a project directory: each session has its own instance of every tool, created with the base directory of the agent's project (and the `DotEnv`) through its constructor, and tools work in that directory, and when they go outside what is granted the security manager denies the access and the denial is reported with its reason (US-20). No grant means no access, and the server starts without any.
- **Server Startup**: The server is started from a self-documented command line, parsed with picocli, for its basic startup options (`--server.port`, `--uzzo.tools.dir`); `--help`, `-h` or `/h`, or a wrong parameter, shows the syntax message.
- **Tools**: Tools are jars dropped in a tools directory (default `./tools`), outside the server's own classpath, which is how the policy identifies them. A tool is a class with methods annotated as LangChain4j tools (`@Tool`); the server scans the jars at startup and registers their tools through Spring AI MCP, with one instance per session. The server provides a tool to register an agent; the tools shipped are the `GetPublicAddress` demo (`tools/demo-tools.jar`) and the `Shell` tool (`tools/shell-tools.jar`), which runs pipelines of unix4j commands inside the sandbox. The detail is in `uzz/stories/tools/scope.md`.
- **Indexer**: The `IndexerTools` of uzzo-llm (search, snippets, outline, call neighbors, repository map, summaries) are available as tools, backed by one Lucene index per project that the server owns: stored in `.uzzo-index` of the project, opened, fully rescanned and watched in the background at the first registration of the project in a server run, shared by the sessions of the project and closed at shutdown. Detail and grants in `uzz/stories/indexer/scope.md`.
- **Discovery & Client Library**: A small library for developers writing MCP clients, delivered in the same repository and the same Maven module as the server but as its own jar (a separate Maven Assembly output, like `demo-tools.jar`) that contains only client classes and depends neither on Spring nor on the server. First content: (1) service discovery: it browses `_mcp._tcp.local.` and returns every server found within a configurable timeout (default a few seconds), each with host, port and endpoint path; when none answers in time it fails with a clear error. (2) A ready-made MCP client helper: it builds a LangChain4j MCP client (`StreamableHttpMcpTransport`) from a discovered server (the first one unless the caller chooses another), or from an explicit URL. (3) A LangChain4j `ToolProvider` (`McpToolProvider`) built on that client, so a LangChain4j service (`AiServices`) gets the server's tools with `AiServices.builder().toolProvider(...)`; the developer keeps full control of the model, memory and service, and the provider exposes the tools of one server (the first found, or the one the caller picks). The provider does not reconnect: the server may restart on a new random port, so when its server is gone a tool call fails with a clear error that the LangChain4j service sees as a tool error, and the developer builds a new provider, which discovers again. Other utilities are added later, and non-Java clients use the standard mDNS/DNS-SD records directly.

### Tool configuration (DotEnv)
Tools need settings (an API key, a URL, a path), but the sandbox denies tool code access to system properties and environment variables that the administrator has not listed for it, and to the server's files. `DotEnv` is how a tool gets its settings anyway: a small read-only interface, with a base class `DefaultDotEnv`. The server extends it to configure and enforce one rule, the prefix `uzzo.tools`: a tool asks for a plain name, and the server looks for it only under that prefix, never outside it.

For example, `get("api_key")` is looked up in this order, and the first source that has it wins: the property `-Duzzo.tools.api_key`, the file named by `-Dlazyjava.dotenv`, the environment variable `UZZO_TOOLS_API_KEY`, `./.env` and `config/.env`. The command line therefore overrides the environment, which overrides the files. The server creates the instance once at startup, reads the files once, and hands it to each tool through its constructor (a tool class with a constructor that takes a `DotEnv`). Because the server's subclass does the reading on behalf of the server, the tool uses the instance freely while it still has no permission of its own to touch properties, the environment or those files. A default file that does not exist is ignored; a `-Dlazyjava.dotenv` file that does not exist stops the server with an error. The user story is `tools/US-000028`, and the full text is in `uzz/stories/tools/scope.md`.

### Tool grants file
Some libraries read the environment or the system properties themselves and cannot be made to use `DotEnv`. The Server Administrator can approve that, tool by tool, in `config/tool-grants.json`: JSON with comments, read once at startup.

```jsonc
{
  // <jar>!<class>
  "my-tools.jar!com.example.ReportTool": {
    "varenv":   { "r": ["REPORT_HOME", "PATH"] },
    "sysprops": { "r": ["user.home"], "rw": ["report.locale"] },
    "fs":       { "r": ["~/.config/report/"], "rw": ["/var/reports/out/"] }
  }
}
```

Names are exact, each listed once per resource type; the modes are `r` and `rw` (which includes read). `varenv` takes the same modes, although the JVM never writes a variable. `getenv()`, `getProperties()` and `setProperties` stay denied. The resource `fs` lists files and directories: a name with a trailing `/` is a directory and covers everything under it, a name without it is exactly that file; `r` allows reading and listing, `rw` also creating, changing, deleting and renaming, and executing is never allowed. A name is an absolute path or starts with `~/`, which the server replaces at startup by the home directory (`user.home`) of the user running the server, so the grant is on an absolute path; relative paths, `~user` and `..` are refused. The check is on canonical paths, so `..` and links that lead outside do not match, the closed installation folder wins over the file, and the grants add to the directory grants of the agent (`sandbox/US-000043`). These grants are decided by the administrator only: agents do not request them, no dialog is shown and they have no lifetime. A written property changes for the whole JVM and stays changed. A missing file means no grants; an invalid one stops the server. The stories are `sandbox/US-000039`, `sandbox/US-000040` and `sandbox/US-000043`.

### Grants catalogue
Every grant the server knows, in one place. Stories and domain scopes name only the grants they need and refer here for the full list.

Grants of an agent (requested at registration as `resource:mode:target`, decided by the person in the dialog):

| grant | what it opens | lifetimes | stories |
|-------|---------------|-----------|---------|
| `fs:r:<dir>`, `fs:rw:<dir>` | read, or read and write, everything under a directory | ASK, SESSION, DURATION | sandbox/US-000024 |
| `http:r:/`, `https:r:/` | outgoing connections over http and https | ASK, SESSION, DURATION | sandbox/US-000025 |
| `userinfo:r:/` | look up the user and group that own files | ASK, SESSION, DURATION | sandbox/US-000044 |
| `process:e:mvn` | start the Maven executable of the call (with the grants-file `processes`) | ASK, SESSION, DURATION | server/US-000053, sandbox/US-000054, server/US-000058 |

Grants of the administrator (`config/tool-grants.json`, per tool, no dialog, no lifetime):

| resource | modes | names | stories |
|----------|-------|-------|---------|
| `varenv` | `r`, `rw` | exact environment variable names | sandbox/US-000039, sandbox/US-000040 |
| `sysprops` | `r`, `rw` | exact system property names | sandbox/US-000039, sandbox/US-000040 |
| `fs` | `r`, `rw` | absolute or `~/` files and directories | sandbox/US-000043 |
| `jvm` | `e` | `shutdownHooks`, `setContextClassLoader`, `accessDeclaredMembers`, `modifyThread`, `enableContextClassLoaderOverride`, `processes` | sandbox/US-000042, indexer/US-000048, sandbox/US-000054, sandbox/US-000057 |

`processes` is the only `jvm` operation that also needs a person's grant (`process:e:mvn`). Any name not in this catalogue is refused when the file is read.

### Server installation folder
The folder the server runs from (`bin/`, `config/`, `lib/`, `tools/`, `log/`, `.env`) is closed to tools for reading and writing, whatever has been granted, and its parent directories cannot be renamed or deleted by a tool. Only the reading of class and jar files that class loading needs stays allowed. A tools directory configured outside this folder is closed to writing, renaming and deleting too (`sandbox/US-000038`).

### Session management and life cycle
An MCP session starts when a client sends `initialize`: Spring AI MCP creates it and returns its id in the `Mcp-Session-Id` header, and the client sends that header on every later request (`tools/list`, `tools/call`, ...). There is no cookie or login: the id is the only link between requests. Spring AI keeps the protocol state of a session in memory, so a restart ends every session; nothing about sessions or their grants survives it. The session ends when the client closes it (HTTP `DELETE` on the endpoint, `endSession()` of the client library), when it expires for inactivity (default 30 minutes, `uzzo.sessions.idle-timeout`), or when the server stops.

The server keeps its own registry of sessions, keyed by the session id, because it cannot attach state to Spring AI's session object. An entry holds what the server knows about the session: the registered agent (if any), its grants, the tool instances and the class loaders of the session, and the time of the last use. A session that has not registered an agent has no grants and no base directory. Registering again in the same session replaces the agent, its grants and the tool instances. When a session ends, its entry is removed: grants bound to the session end with it, its tool instances are discarded and its class loaders are closed. Spring AI MCP gives no callback when a session ends, so the server sees the `DELETE` with a servlet filter and expires idle sessions itself (`sandbox/US-000023`); it never relies on the client closing the session.

Every tool call runs in a call context (`sandbox/US-000022`): the session id, the agent id and the call id, kept in an inheritable thread-local. The context is only the pointer; what a session may do is looked up in the registry by its id. The sandbox cannot be given a session when it checks a permission (`SecurityManager.checkPermission` gets only the permission), and one session can have several calls running at once, which is why the call is found through the thread.

### Tool threading model
Server threads (the servlet container's and the Reactor workers behind it) are pooled and reused. That is safe because the call context is set when a tool call starts and cleared when it ends, on the same thread, so a reused thread never carries the context of a previous call.

Tool code is isolated by class loader per session and tool, not by thread discipline. Every session gets its own `ToolClassLoader` for each tool class, created when the session first uses the tool and closed when it ends. The tool classes and their instances, static fields, executors and threads therefore belong to one session: a static pool created by a tool in session S1 is not the pool of session S2, because S2 has its own copy of the class. This replaces any rule about not reusing threads. The class loader type stays how the sandbox tells tool code from server code (`tools/US-000002`).

At startup the server scans the jars once to discover tool classes and their `@Tool` methods; it loads the classes without initialising them and without creating instances, with a discovery class loader that is dropped afterwards.

Threads: the SecurityManager does not stop a tool from starting threads of its own (a thread in the tool's own group needs no permission; `DenyByDefaultTest` shows a tool using threads and `CompletableFuture`); controlling threads or thread groups outside its own is denied. What such threads can do is checked like the call's: a thread started by a tool inherits the call context at creation, a thread that outlives its call keeps an ended context (grants limited to that call no longer apply to it), and a pool or static state belongs to the session by the class loader rule above.

What this does not isolate: state shared through the JDK or the server (for example the common fork-join pool or other JDK-wide statics) stays shared. Which server classes a tool can see through the parent class loader is an open point (class visibility whitelist).

### JVM exit hooks for tools (decision taken, sandbox/US-000042)
Problem: the `GitTools` of uzzo-llm fail under the sandbox. `GitInit` is denied with `Denied ("java.lang.RuntimePermission" "shutdownHooks")`, because shutdown hooks are never granted to tool code (`sandbox/US-000021`, `DenyByDefaultTest`).

Cause (read in the JGit source): `Runtime.addShutdownHook` is called in one place only, `CleanupService.register`, which is called from the constructor of the enum singleton `org.eclipse.jgit.internal.util.ShutdownHook`. It is first reached by the static initialiser of `FS.FileStoreAttributes`, which `GitInit` hits through `RepositoryCache.FileKey.isGitRepository(basepath, FS.DETECTED)`. The `SecurityException` is thrown inside an enum constructor, so it becomes an `ExceptionInInitializerError` and `ShutdownHook` and `FileStoreAttributes` stay broken for the life of the tool's class loader: every later Git tool of that session is likely to fail too, not only `GitInit`. The `JdkWarmup` approach (initialise before the manager is installed) does not help, because JGit is loaded by a `ToolClassLoader`, with tool code on the stack.

What the listeners are for: cleanup when the JVM exits abnormally, nothing in normal operation. `LockFile` removes its `.lock` file (`index.lock`, ref locks) while it holds a lock; `FS.FileStoreAttributes` shuts down the executor that saves filesystem timestamp measurements; `GC` and `CloneCommand` (not used by uzzo-llm) clean up half-done work. If the hooks never run, the only visible effect is a stale `.lock` file when the server is killed in the middle of a Git write.

Options considered:
1. **Allow `shutdownHooks` always** (one line in `alwaysAllowed`, `DenyByDefaultTest` case flipped). Smallest change, but every tool can register hooks that run at JVM exit and keep its class loader alive; the sandbox cannot tell JGit's call from a tool's own, since a tool jar can define classes in any package.
2. **Rewrite the call in the tool's bytecode**: `ToolClassLoader.defineClass` replaces `Runtime.addShutdownHook(Thread)` with a call to a server shim (`ToolRuntime.addShutdownHook(Runtime, Thread)`) that does nothing. `java.lang.Runtime` cannot be replaced (a non-bootstrap loader cannot define `java.*`, and `--patch-module java.base` would change the server too). It needs ASM (the project targets Java 21) and covers only direct calls, which is enough since reflection and method handles are already denied. Tools can then never register hooks, and the enum initialises normally.
3. **A grant**, the same way environment variables are handled: a resource `jvm` with an operation `e` (next to `r` and `rw`), declared by the tool with `@ToolResource` and listed in the tool grant file (`config/tool-grants.json`) like `varenv` and `sysprops`, so that a tool gets the permission only when the file allows it for that tool class.

Decision: option 3. Options 1 and 2 stay as the fallback and as a comparison: 2 is the strictest (no tool can register a hook), 1 is the smallest. If the hook is granted, the sandbox allows `RuntimePermission shutdownHooks` only for a call whose session holds the `jvm:e` grant, like the other grants (`sandbox/US-000024`, `sandbox/US-000025`).

Settled in uzzo-llm: the operation is `e`, the resource is `jvm`, and the entry is `"jvm": { "e": ["shutdownHooks"] }` in `config/tool-grants.json`, next to `varenv` and `sysprops`, for example for `<jar>!ste.llm.tools.GitTools`. The grant comes from the file only, like the other entries of the file: no session or call context is needed. The operations `jvm` lists are `shutdownHooks`, `setContextClassLoader`, `accessDeclaredMembers`, `modifyThread`, `enableContextClassLoaderOverride` (sandbox/US-000057) and `processes` (the `Maven` tool, `uzz/stories/server/scope.md`) (JGit's `WorkQueue` starts its pool in a static initializer and detaches its threads from the context class loader); any other name is refused when the file is read. Other JVM-wide operations (for example `Runtime.exit`) stay never granted until a story needs them.

## In-Scope Capabilities
* **Transport & MCP Protocol**:
  - [ ] Clean Maven + Spring Boot + Spring AI MCP server project setup (executable jar)
  - [ ] Streamable HTTP MCP transport endpoint (default Spring address binding; no custom address binding or HTTP authentication)
  - [ ] Port taken from Spring's `server.port` (`--server.port` on the command line); when none is given, a random free port is chosen by the OS and logged
  - [ ] Port in use (explicit or random) advertised over UDP with mDNS/DNS-SD as `_mcp._tcp.local.` (SRV: host and port; TXT: `path`, `version`), announced at startup and withdrawn at shutdown, using the JmDNS library
  - [ ] Failure to start the advertisement does not stop the server; a warning is logged
  - [ ] Distribution package (tar.gz and directory) built by the Maven Assembly plugin, with a launcher script (`bin/uzzo-mcp`), the server jar in `lib/`, `config/`, `tools/` and `log/` directories, so the server starts with one command
  - [ ] Tool failures, including policy denials, returned to the MCP client as tool errors without stack traces
* **Security & Sandboxing**:
  - [ ] Custom `SecurityManager` installed by the application as early as possible at startup on Java 21 (`-Djava.security.manager=allow`)
  - [ ] Server refuses to start when the `SecurityManager` cannot be installed, so it never runs unsandboxed
  - [ ] Code-source-based enforcement: pass-through for all server classes; the rules apply only to classes loaded from the tools directory while on the call stack
  - [ ] Deny-by-default for tool code: nothing is allowed unless explicitly granted; never granted are network connections/listeners, external process execution `exec`, JVM exit, reflection, class loader creation and access to other class loaders (`getClassLoader`, `setContextClassLoader`), native libraries (`loadLibrary.*`), Unix domain sockets, JMX management, logging control, standard stream redirection, thread control, and system property and environment variable access not listed in the grants file
  - [ ] Shutdown hooks for tools through the `jvm` resource with the mode `e` of the grants file (`"jvm": { "e": ["shutdownHooks"] }`): a tool, and the libraries it uses, may register and remove shutdown hooks only when the file lists them for that tool class (sandbox/US-000042)
  - [ ] Tool access to anything not always allowed requires an active grant: a directory with mode `r` or `rw`, internet hosts to connect to, or `userinfo:r:/` to look up file owners; no grant means denied, and the server still starts
  - [ ] Filesystem grants confine tools strictly to the granted directories, blocking path traversal and links resolving outside them
  - [ ] The server's installation folder is closed to tools for reading and writing, whatever has been granted; a tools directory outside it cannot be changed by tools
  - [ ] Grants file `config/tool-grants.json` (JSON with comments): per tool (`<jar>!<class>`), the `varenv` and `sysprops` names and the `fs` files and directories it may access, with mode `r` or `rw`; an invalid file stops the server
  - [ ] Tool code reads and writes what the grants file lists for it; bulk access to variables and properties stays denied
  - [ ] Grant `userinfo:r:/` for looking up the user and group that own files, requested by the agent and decided by the person (detail in `uzz/stories/sandbox/scope.md`)
  - [ ] Files and directories in the grants file (`fs`, mode `r` or `rw`): a trailing `/` makes a name a directory, `~/` is replaced at startup by the home directory of the server's user and the grant is on the absolute path, canonical-path checks, the installation folder stays closed (sandbox/US-000043)
  - [ ] Registration without the model: HTTP endpoint with the same fields, validation and result as the tool, in an existing MCP session, and a method of the client library that uses it
  - [ ] Desktop dialog (Swing, FlatLaf look and feel) asking the person to decide each access requested by the agent; a grant becomes active only when granted; without a display, or when the dialog cannot be shown, the request is denied
  - [ ] Internet grants for `http` and `https` only, without restriction on hosts or URLs in v1
  - [ ] Grant lifetime chosen by the person for each grant in the dialog: ask every time (default), until the end of the agent's session, or for a given amount of time; never forever
  - [ ] Ask every time: when a tool call first uses an `ASK` grant, a dialog naming the agent, the tool and the access asks the person; the answer lasts until that call ends
  - [ ] Session of an agent: the MCP session bound to the agent id at registration; a call from an unregistered session has no grants
  - [ ] Denied operations logged server-side with their reason
* **Server Startup**:
  - [ ] Self-documented command line for the basic startup options (`--server.port`, `--uzzo.tools.dir`), parsed with picocli before anything starts; `--help`, `-h` or `/h`, or a wrong parameter, shows the syntax message (a wrong parameter with an error and exit status 2)
* **Tools** (detail in `uzz/stories/tools/scope.md`):
  - [ ] Tool jars loaded from the tools directory, discovered through `@Tool` (methods may have parameters) and registered through Spring AI MCP; each session gets its own instance of every tool and its own `ToolClassLoader` per tool class, created with the agent's base directory and the `DotEnv`
  - [ ] `DotEnv` for tools: settings read through the server's `DotEnv` under the prefix `uzzo.tools` (property, `-Dlazyjava.dotenv` file, environment, `./.env`, `config/.env`), given to a tool through its constructor; session-managed `uzzo.dirs.project` and `uzzo.dirs.tmp` values are exposed separately
  - [ ] Server tool to register an agent and request grants
  - [ ] Tools provided: the `GetPublicAddress` demo (`tools/demo-tools.jar`) and the read-only `Shell` tool (`tools/shell-tools.jar`, a pipe-only expression over unix4j commands, output truncated at 2 KB with the full output in a file of the session temporary directory)
  - [ ] `Maven` tool from uzzo-llm, allowed only with the session grant `process:e:mvn` and the grants-file entry `"jvm": { "e": ["processes"] }`; the build runs outside the sandbox (accepted risk, warned in scope, README and log; detail in `uzz/stories/server/scope.md`)
  - [ ] Session temporary directory, always allowed to the tools of the session for reading and writing and removed when the session ends
* **Discovery & Client Library**:
  - [ ] Client library jar built by the Maven Assembly plugin from the same module, containing only client classes (no Spring, no server classes) and shipped in the final package
  - [ ] Discovery API: browse `_mcp._tcp.local.` and return all servers found (host, port, endpoint path) within a configurable timeout (default a few seconds)
  - [ ] Discovery fails with a clear error when no server answers within the timeout
  - [ ] MCP client helper that builds a LangChain4j MCP client over Streamable HTTP from a discovered server (first one by default, or one chosen by the caller) or from an explicit URL
  - [ ] LangChain4j `ToolProvider` (`McpToolProvider`) for one server, built from discovery or an explicit URL, usable in `AiServices.builder().toolProvider(...)`
  - [ ] `endSession()` in the client library: sends the HTTP `DELETE` of the MCP session so the server drops the agent's grants at once; the provider is not usable afterwards
  - [ ] When the provider's server is gone, tool calls fail with a clear error reported to the LangChain4j service as a tool error; no reconnection and no retry

## Out-of-Scope / Future Enhancements
* `stdio` transport support (explicitly dropped in favor of Streamable HTTP)
* Raw TCP/Unix socket custom framing protocol
* Custom network address binding configuration (only the port is configurable, through Spring's `server.port`)
* HTTP/endpoint authentication (e.g., Spring Security, OAuth2, API keys); v1 runs unauthenticated on the default Spring binding while exposing the `Shell` tool, which reads files inside the granted directories, which is an accepted risk for trusted networks only; the mDNS advertisement makes the server easy to find on the local network, which increases this exposure
* Discovery beyond the local network segment (multicast routing, unicast DNS-SD, wide-area discovery); multicast is often blocked in Docker bridge networks, some VPNs and guest Wi-Fi, where clients must use an explicit URL
* Disabling or customising the advertisement (service name, service type, extra TXT records) by configuration
* Other client-library utilities beyond discovery and the MCP client helper, and a test harness for tool developers
* A helper that builds the whole `AiServices` instance (model, memory, tools) for the developer: the library only provides the `ToolProvider`
* A Spring Boot starter or auto-configuration for the client library (the client jar stays Spring-free)
* Automatic re-discovery, reconnection, retry or continuous tracking of a server that restarted on a new port
* A `ToolProvider` merging the tools of several servers (and the tool-name clash rules that would need)
* Client libraries for languages other than Java (they can use standard mDNS/DNS-SD directly)
* Arbitrary Spring Boot command-line options (any other setting goes through `JAVA_OPTS` with `-D` or `config/application.properties`)
* Windows launcher scripts, an installer or a container image for the distribution package
* Splitting the project into several Maven modules (the client library is a second assembly of the single module)
* Limiting the number or lifetime of threads a tool starts (the SecurityManager does not): not in v1
* Persistence of sessions across restarts
* Unattended acceptance of grants (policies, pre-approved agents or projects): to be scoped later
* Grants that never expire, and any persistence of grants across restarts
* Network access, external process execution (`exec`) other than the Maven executable of the `Maven` tool, or database access for tools in v1
* Tools-specific exclusions (logging from tools, `uzzo-tools-unit`, reloading tool jars, and for the `Shell` tool: file mutation, redirection and other shell syntax, external processes): see `uzz/stories/tools/scope.md`
* Per-client policies, and per-tool policies other than the grants file (which covers only `varenv`, `sysprops`, `jvm` and `fs`)
* Other resource types in the grants file, wildcards in names, and reloading the file while the server runs
* Showing a tool a value different from the server's, or a private copy of a property (no Java agent)
* Running on Java 24 or later: the `SecurityManager` is permanently disabled from JDK 24 (the project targets Java 21 LTS), so a replacement sandbox is a separate effort

## Technical Context & Infrastructure
* **Development Toolchain**: Java 21 (LTS) + Maven + Spring Boot 4.2 + Spring AI 2.1 (`spring-ai-starter-mcp-server-webmvc`) + LangChain4j (`@Tool` annotation for tool discovery) + Maven Assembly plugin (final package with `tools/demo-tools.jar`, `tools/shell-tools.jar` and the client library jar) + JmDNS (mDNS/DNS-SD advertisement and discovery) + picocli (command line)
* **Target Systems/Platforms**: Standalone JVM 21 server (`-Djava.security.manager=allow`); Java 23 is the ceiling because the `SecurityManager` is permanently disabled from JDK 24
* **Project Reference Docs**:
  - Project Overview: `uzz/project/overview.md`
  - Coding Standard: `uzz/project/coding_standard.md`
  - Development Framework: `uzz/project/development_framework.md`

### Keywords
* scope
* uzzomcp
* spring-ai
* mcp
* streamable-http
* security-manager
* java-21
* sandbox
* code-source
* grants
* javafx
* atlantafx
* agent
* session
* tools-directory
* langchain4j
* packaging
* demo-tools
* random-port
* mdns
* dns-sd
* jmdns
* discovery
* client-library
* picocli
* command-line
* tool-provider
* deny-by-default
* dotenv
* aiservices
* shell
* unix4j
* grants-file
* varenv
* sysprops
* fs
* installation-folder
* maven
* process-grant
