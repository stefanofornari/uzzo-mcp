# Project Name: UzzoMCP Server
**Version:** 0.0.0-SNAPSHOT

## Overall Description
A standalone Java 21 MCP (Model Context Protocol) server built with Spring Boot, Spring AI MCP, and Maven. The server exposes MCP tools over Streamable HTTP (no `stdio` or custom raw socket transport) and executes tools under a custom JVM `SecurityManager` to enforce strict resource access boundaries.

Functional domains:
- **Transport & MCP Protocol**: Exposes the MCP server endpoint over Streamable HTTP using Spring AI MCP (for clients such as LangChain4j `StreamableHttpMcpTransport`), using default Spring address binding with no HTTP authentication in v1. The port is Spring's `server.port` (so `--server.port=NNNN` on the command line); when none is given, the server asks the OS for a free port (port 0) and logs the port it actually got. Whatever port is in use, explicit or random, is advertised on the local network over UDP with mDNS/DNS-SD (service type `_mcp._tcp.local.`; SRV carries host and port, TXT carries the endpoint `path` and the server `version`), so that clients can connect automatically. The advertiser is server code (unrestricted by the sandbox), announces at startup, answers client queries, and withdraws the announcement (goodbye) at shutdown; if it cannot start (e.g. no multicast-capable interface), the server still starts and logs a warning. A tool failure, including a policy denial, is reported to the client as an MCP tool error (never as a transport error and never with a stack trace).
- **Security & Sandboxing**: The application installs a custom `SecurityManager` as early as possible at startup, before the Spring context is created; `-Djava.security.manager=allow` only permits that installation. Enforcement is based on the code source: the policy is a pass-through (effectively unrestricted) for every class that is part of the server, and the rules apply only to classes loaded from the tools directory (`ProtectionDomain`/code source), whenever such a class is on the call stack. Server, Spring and JDK code are therefore transparent, so the server itself can still listen on its socket, read its own files and exit; no per-thread marking is used. For tool code, filesystem access, network connections and other resources are denied unless an active grant covers them (see below), and the filesystem is confined to the granted directories, blocking path traversal and links (symlinks/junctions) that resolve outside them. Denied operations are reported as tool errors and logged server-side with their reason (see `server/US-000020`). Tool code is denied everything by default: only what is explicitly granted is allowed. Never granted: network listeners and accepted connections, process execution, JVM exit, reflection beyond the JDK's own, class loader creation and access to other class loaders (`getClassLoader`, `setContextClassLoader`), native libraries (`loadLibrary.*`), Unix domain sockets, JMX management, logging control, shutdown hooks, standard stream redirection, thread control, and direct access to system properties and environment variables. A tool reads its configuration through the server's `DotEnv`: a subclass of the `DefaultDotEnv` base class of `lazyjava-core` (interface and base class scoped in lazy-java, `lazyjava-core/uzz/stories/dotenv/scope.md`). The server's subclass configures and enforces the prefix `uzzo.tools`; the server creates the instance once at startup and hands it to a tool through its constructor (a tool class with a constructor that takes a `DotEnv`): whatever name a tool asks for is looked for under that prefix and never outside it, so `get("api_key")` finds, in this order, `-Duzzo.tools.api_key`, the file named by `-Dlazyjava.dotenv`, the environment variable `UZZO_TOOLS_API_KEY`, `./.env` and `config/.env`; the first source that has the name wins. The subclass reads on behalf of the server, so a tool uses the instance without restrictions on its side while it has no direct access to properties or the environment. The instance is read only. Files are read once at startup. A default file that does not exist is ignored; a `-Dlazyjava.dotenv` file that does not exist stops the server with an error.

Grants: what a tool may touch outside what is always allowed is opened by grants. A grant is a resource and, for the filesystem, a mode: a directory (everything under it) read-only (`RO`) or read-write (`RW`); for the internet, the hosts it may connect to. Grants are requested on behalf of an agent (an MCP client working on a project) and are valid only once accepted. An agent registers through a tool of the server, or without the model through an HTTP request of its client (`POST /uzzo/register` in the MCP session it already has, which the client library wraps), giving its name (e.g. `UzzoCoder`), its id (e.g. `7a84b3ea-eddb-11f1-ae82-976b6c1f3868`), the base directory of its project and the grants it requests, each written as `resource:mode:target` (e.g. `fs:rw:/home/ste/projects/viber`, `https:r:/`). The server shows a desktop dialog (Swing with the FlatLaf look and feel) that names the agent and lists the requested grants, and the person decides each grant on its own (not at all, ask every time, for the session, or for a given amount of time); without a display the request is denied, and a request waits for the answer without a time limit for now. Registering again in the same session replaces the previous registration and asks the person again. Filesystem grants use `fs` with the modes `ro` and `rw`; for the internet only `http` and `https` are supported for now, and restricting what they can reach (hosts, URLs) will be found later. An unattended way to accept grants will be scoped later. Every grant has a limited lifetime and never lasts forever, chosen by the person for each grant in the dialog (the request does not carry a lifetime): `ASK` (ask every time, the default of the dialog), `SESSION` (until the session of the agent ends) or `DURATION` (a given amount of time, for example 10 minutes, at most 24 hours). With `ASK` the grant is kept for the session but never allows anything by itself: the first time a tool call uses it, the server shows a dialog that names the agent, the tool and what the tool wants, and the person allows or denies it for that call; the answer is remembered until the call ends, so a tool that uses the grant many times in one call is asked once, and the next call asks again. This replaces the former `CALL` lifetime, which was bound to the first call that used the grant. Asking at the time of use is possible only when the operation is checked with the call context (see below): operations checked on threads that have no call context, like the redirects of `HttpClient`, are denied, not asked. A dialog of this kind waits for the answer without a time limit for now, like registration; without a display, or when it cannot be shown, or if the waiting thread is interrupted, the operation is denied and a WARN line is logged. A session of an agent is the MCP session in which the agent registered: registration binds the session to the agent id, grants belong to that session, and a tool call from a session that has not registered has no grants. There is no explicit enforcement of a project directory: each session has its own instance of every tool, created with the base directory of the agent's project (and the `DotEnv`) through its constructor, and tools work in that directory, and when they go outside what is granted the security manager denies the access and the denial is reported with its reason (US-20). No grant means no access, and the server starts without any.
- **Server Startup**: The server is started from a self-documented command line, parsed with picocli, for its basic startup options (`--server.port`, `--uzzo.tools.dir`); `--help`, `-h` or `/h`, or a wrong parameter, shows the syntax message.
- **Tools**: Registers and exposes simple file system MCP tools through Spring AI MCP. Tools are packaged as jars dropped in a tools directory (default `./tools`), outside the server's own classpath, which is how the policy identifies them. A tool is a class with methods annotated as LangChain4j tools (`@Tool`); the server scans the jars at startup, discovers these classes and registers their tools through Spring AI MCP. The file system tools provided out of the box (implementation to be provided by the user as such a jar) are not read-only by design: what they may do is limited only by the security policy. The first tool is `GetPublicAddress`, which reads the public IP address from an external internet URL; since tools have no network access in v1, it exists to prove that the policy blocks it. It is delivered in a separate `demo-tools.jar`, built with the Maven Assembly plugin and shipped as `tools/demo-tools.jar` in the final package.
- **Discovery & Client Library**: A small library for developers writing MCP clients, delivered in the same repository and the same Maven module as the server but as its own jar (a separate Maven Assembly output, like `demo-tools.jar`) that contains only client classes and depends neither on Spring nor on the server. First content: (1) service discovery: it browses `_mcp._tcp.local.` and returns every server found within a configurable timeout (default a few seconds), each with host, port and endpoint path; when none answers in time it fails with a clear error. (2) A ready-made MCP client helper: it builds a LangChain4j MCP client (`StreamableHttpMcpTransport`) from a discovered server (the first one unless the caller chooses another), or from an explicit URL. (3) A LangChain4j `ToolProvider` (`McpToolProvider`) built on that client, so a LangChain4j service (`AiServices`) gets the server's tools with `AiServices.builder().toolProvider(...)`; the developer keeps full control of the model, memory and service, and the provider exposes the tools of one server (the first found, or the one the caller picks). The provider does not reconnect: the server may restart on a new random port, so when its server is gone a tool call fails with a clear error that the LangChain4j service sees as a tool error, and the developer builds a new provider, which discovers again. Other utilities are added later, and non-Java clients use the standard mDNS/DNS-SD records directly.

### Session management and life cycle
An MCP session starts when a client sends `initialize`: Spring AI MCP creates it and returns its id in the `Mcp-Session-Id` header, and the client sends that header on every later request (`tools/list`, `tools/call`, ...). There is no cookie or login: the id is the only link between requests. Spring AI keeps the protocol state of a session in memory, so a restart ends every session; nothing about sessions or their grants survives it. The session ends when the client closes it (HTTP `DELETE` on the endpoint, `endSession()` of the client library), when it expires for inactivity (default 30 minutes, `uzzo.sessions.idle-timeout`), or when the server stops.

The server keeps its own registry of sessions, keyed by the session id, because it cannot attach state to Spring AI's session object. An entry holds what the server knows about the session: the registered agent (if any), its grants, the tool instances and the class loaders of the session, and the time of the last use. A session that has not registered an agent has no grants and no base directory. Registering again in the same session replaces the agent, its grants and the tool instances. When a session ends, its entry is removed: grants bound to the session end with it, its tool instances are discarded and its class loaders are closed. Spring AI MCP gives no callback when a session ends, so the server sees the `DELETE` with a servlet filter and expires idle sessions itself (`sandbox/US-000023`); it never relies on the client closing the session.

Every tool call runs in a call context (`sandbox/US-000022`): the session id, the agent id and the call id, kept in an inheritable thread-local. The context is only the pointer; what a session may do is looked up in the registry by its id. The sandbox cannot be given a session when it checks a permission (`SecurityManager.checkPermission` gets only the permission), and one session can have several calls running at once, which is why the call is found through the thread.

### Tool threading model
Server threads (the servlet container's and the Reactor workers behind it) are pooled and reused. That is safe because the call context is set when a tool call starts and cleared when it ends, on the same thread, so a reused thread never carries the context of a previous call.

Tool code is isolated by class loader per session, not by thread discipline. Every session gets its own `ToolClassLoader` for each tool jar, created when the session first uses tools and closed when it ends. The tool classes and their instances, static fields, executors and threads therefore belong to one session: a static pool created by a tool in session S1 is not the pool of session S2, because S2 has its own copy of the class. This replaces any rule about not reusing threads. The class loader type stays how the sandbox tells tool code from server code (`tools/US-000002`).

At startup the server scans the jars once to discover tool classes and their `@Tool` methods; it loads the classes without initialising them and without creating instances, with a discovery class loader that is dropped afterwards.

Threads: the SecurityManager does not stop a tool from starting threads of its own (a thread in the tool's own group needs no permission; `DenyByDefaultTest` shows a tool using threads and `CompletableFuture`); controlling threads or thread groups outside its own is denied. What such threads can do is checked like the call's: a thread started by a tool inherits the call context at creation, a thread that outlives its call keeps an ended context (grants limited to that call no longer apply to it), and a pool or static state belongs to the session by the class loader rule above.

What this does not isolate: state shared through the JDK or the server (for example the common fork-join pool or other JDK-wide statics) stays shared. Which server classes a tool can see through the parent class loader is an open point (class visibility whitelist).

### JVM exit hooks for tools (decision taken, to be scoped in uzzo-llm)
Problem: the `GitTools` of uzzo-llm fail under the sandbox. `GitInit` is denied with `Denied ("java.lang.RuntimePermission" "shutdownHooks")`, because shutdown hooks are never granted to tool code (`sandbox/US-000021`, `DenyByDefaultTest`).

Cause (read in the JGit source): `Runtime.addShutdownHook` is called in one place only, `CleanupService.register`, which is called from the constructor of the enum singleton `org.eclipse.jgit.internal.util.ShutdownHook`. It is first reached by the static initialiser of `FS.FileStoreAttributes`, which `GitInit` hits through `RepositoryCache.FileKey.isGitRepository(basepath, FS.DETECTED)`. The `SecurityException` is thrown inside an enum constructor, so it becomes an `ExceptionInInitializerError` and `ShutdownHook` and `FileStoreAttributes` stay broken for the life of the tool's class loader: every later Git tool of that session is likely to fail too, not only `GitInit`. The `JdkWarmup` approach (initialise before the manager is installed) does not help, because JGit is loaded by a `ToolClassLoader`, with tool code on the stack.

What the listeners are for: cleanup when the JVM exits abnormally, nothing in normal operation. `LockFile` removes its `.lock` file (`index.lock`, ref locks) while it holds a lock; `FS.FileStoreAttributes` shuts down the executor that saves filesystem timestamp measurements; `GC` and `CloneCommand` (not used by uzzo-llm) clean up half-done work. If the hooks never run, the only visible effect is a stale `.lock` file when the server is killed in the middle of a Git write.

Options considered:
1. **Allow `shutdownHooks` always** (one line in `alwaysAllowed`, `DenyByDefaultTest` case flipped). Smallest change, but every tool can register hooks that run at JVM exit and keep its class loader alive; the sandbox cannot tell JGit's call from a tool's own, since a tool jar can define classes in any package.
2. **Rewrite the call in the tool's bytecode**: `ToolClassLoader.defineClass` replaces `Runtime.addShutdownHook(Thread)` with a call to a server shim (`ToolRuntime.addShutdownHook(Runtime, Thread)`) that does nothing. `java.lang.Runtime` cannot be replaced (a non-bootstrap loader cannot define `java.*`, and `--patch-module java.base` would change the server too). It needs ASM (the project targets Java 21) and covers only direct calls, which is enough since reflection and method handles are already denied. Tools can then never register hooks, and the enum initialises normally.
3. **A grant**, the same way environment variables are handled: a resource `jvm` with an operation `e` (next to `ro`, `rw` and `r`), declared by the tool with `@ToolResource` and listed in the tool grant file, so that a tool gets the permission only when it declares it and the grant is accepted.

Decision: option 3. Options 1 and 2 stay as the fallback and as a comparison: 2 is the strictest (no tool can register a hook), 1 is the smallest. If the hook is granted, the sandbox allows `RuntimePermission shutdownHooks` only for a call whose session holds the `jvm:e` grant, like the other grants (`sandbox/US-000024`, `sandbox/US-000025`).

Open points, to settle when scoping in uzzo-llm (resources domain) and then here: the meaning and spelling of the operation `e` (assumed: exit hooks) and of the target; what exactly the tool grant file is and where it lives (it is not in the repositories yet); how the declaration is written in uzzo-llm (a new `ResourceType`, for example `JVM`, next to `VARIABLES` and `PROPERTIES`); whether the grant is requested by the agent at registration (`jvm:e:...`) or taken from what the tool declares; and whether the `jvm` resource will later cover other JVM-wide operations (for example `Runtime.exit`, which stays never granted for now).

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
  - [ ] Deny-by-default for tool code: nothing is allowed unless explicitly granted; never granted are network connections/listeners, external process execution `exec`, JVM exit, reflection, class loader creation and access to other class loaders (`getClassLoader`, `setContextClassLoader`), native libraries (`loadLibrary.*`), Unix domain sockets, JMX management, logging control, shutdown hooks, standard stream redirection, thread control, and direct system property and environment variable access
  - [ ] JVM exit hooks (`shutdownHooks`) for tools through a `jvm` resource with operation `e`, declared by the tool and listed in the tool grant file, instead of a blanket denial (see "JVM exit hooks for tools"; to be scoped in uzzo-llm first)
  - [ ] `DotEnv` for tools: the server extends the `lazyjava-core` `DefaultDotEnv` to configure and enforce the prefix `uzzo.tools` (property, `-Dlazyjava.dotenv` file, environment, `./.env`, `config/.env`); the interface and base class live in lazy-java and the server depends on a released `lazyjava-core`
  - [ ] Tool access to anything not always allowed requires an active grant: a directory with mode `RO` or `RW`, or internet hosts to connect to; no grant means denied, and the server still starts
  - [ ] Filesystem grants confine tools strictly to the granted directories, blocking path traversal and links resolving outside them
  - [ ] Registration without the model: HTTP endpoint with the same fields, validation and result as the tool, in an existing MCP session, and a method of the client library that uses it
  - [ ] Desktop dialog (Swing, FlatLaf look and feel) asking the person to decide each access requested by the agent; a grant becomes active only when granted; without a display, or when the dialog cannot be shown, the request is denied
  - [ ] Internet grants for `http` and `https` only, without restriction on hosts or URLs in v1
  - [ ] Grant lifetime chosen by the person for each grant in the dialog: ask every time (default), until the end of the agent's session, or for a given amount of time; never forever
  - [ ] Ask every time: when a tool call first uses an `ASK` grant, a dialog naming the agent, the tool and the access asks the person; the answer lasts until that call ends
  - [ ] Session of an agent: the MCP session bound to the agent id at registration; a call from an unregistered session has no grants
  - [ ] Denied operations logged server-side with their reason
* **Server Startup**:
  - [ ] Self-documented command line for the basic startup options (`--server.port`, `--uzzo.tools.dir`), parsed with picocli before anything starts; `--help`, `-h` or `/h`, or a wrong parameter, shows the syntax message (a wrong parameter with an error and exit status 2)
* **Tools**:
  - [ ] Tool of the server (not a tool jar) to register an agent: name, id and the requested grants (`resource:mode:target`, e.g. `fs:rw:/home/ste/projects/viber`, `https:r:/`); the call returns which grants were accepted and which denied
  - [ ] Tool registration and invocation wired through Spring AI MCP
  - [ ] Manual-validation aids: a collection of `curl` scripts in `scripts/` (open a session, list tools, call a tool, full roundtrip)
  - [ ] Each session gets its own instance of every tool, created with the base directory given when the agent registered
  - [ ] Each session gets its own `ToolClassLoader` per tool jar, created when the session first uses tools and closed when it ends: tool classes, statics, pools and threads never cross sessions (see Tool threading model)
  - [ ] Server-side registry of sessions (agent, grants, tool instances, class loaders, last use) removed when the session ends or expires
  - [ ] Tool jars loaded at startup from the tools directory (default `./tools`, overridable by configuration)
  - [ ] Tool discovery by scanning the jars for classes with LangChain4j `@Tool`-annotated methods, registered through Spring AI MCP
  - [ ] Simple file system tools provided out of the box (user-provided implementation, delivered as a tool jar), including ones that modify files, restricted only by the security policy
  - [ ] `GetPublicAddress` tool (user-provided implementation, delivered as a tool jar) that reads the public IP address from an external internet URL and whose network access must be blocked by the policy
  - [ ] Final package built with the Maven Assembly plugin, shipping `tools/demo-tools.jar` (a separate jar holding the `GetPublicAddress` demo tool) next to the server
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
* HTTP/endpoint authentication (e.g., Spring Security, OAuth2, API keys); v1 runs unauthenticated on the default Spring binding while exposing file system tools (including writes inside the allowed roots), which is an accepted risk for trusted networks only; the mDNS advertisement makes the server easy to find on the local network, which increases this exposure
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
* Logging from tools (parked): logging is configured in the server, which opens a given directory to the tools for it; to be scoped once we have settled how resources are opened to tools
* A `uzzo-tools-unit` jar for tool developers (parked): the `DotEnv` (from `lazyjava-core`) interface or a dummy of it, to unit-test tools and to specify what a tool may use; to be scoped later together with the tool annotation contract
* Network access, external process execution (`exec`), or database access for tools in v1
* Tools with parameters (the tool annotation contract is deferred; for now only parameterless tools are registered)
* Adding, removing or reloading tool jars while the server runs (a restart picks up changes)
* Per-tool or per-client policies (a single policy applies to all tools)
* Running on Java 24 or later: the `SecurityManager` is permanently disabled from JDK 24 (the project targets Java 21 LTS), so a replacement sandbox is a separate effort

## Technical Context & Infrastructure
* **Development Toolchain**: Java 21 (LTS) + Maven + Spring Boot 4.2 + Spring AI 2.1 (`spring-ai-starter-mcp-server-webmvc`) + LangChain4j (`@Tool` annotation for tool discovery) + Maven Assembly plugin (final package with `tools/demo-tools.jar` and the client library jar) + JmDNS (mDNS/DNS-SD advertisement and discovery) + picocli (command line)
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
