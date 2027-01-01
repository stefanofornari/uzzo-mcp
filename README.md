# UzzoMCP Server

A standalone **Java 21** Model Context Protocol (MCP) server built with **Spring Boot**, **Spring AI MCP**, and **Maven**. UzzoMCP exposes MCP tools over **Streamable HTTP** and executes them under a custom JVM `SecurityManager` (`-Djava.security.manager=allow`) to enforce strict resource access boundaries.

## High-Level Overview

- **Transport & MCP Protocol**: Exposes a persistent MCP endpoint over Streamable HTTP via Spring AI MCP (compatible with clients such as LangChain4j `StreamableHttpMcpTransport`), using default Spring network binding and no HTTP authentication in v1.  
- **Security & Sandboxing**: Enforces deny-by-default resource policies through a custom JVM `SecurityManager` on Java 21—blocking network access, external process execution (`exec`), JVM exit, and system property changes, while confining filesystem access strictly to configured allowed root directories (blocking path traversal and outside-pointing links).  
- **Tools**: Registers and exposes file system MCP tools through Spring AI MCP under active resource policy enforcement. Supported `@Tool` method parameters appear in MCP input schemas, are converted from call arguments, and invalid or missing values return safe tool errors.

## Session management and life cycle
An MCP session starts when a client sends `initialize`: Spring AI MCP creates it and returns its id in the `Mcp-Session-Id` header, and the client sends that header on every later request (`tools/list`, `tools/call`, ...). There is no cookie or login: the id is the only link between requests. Spring AI keeps the protocol state of a session in memory, so a restart ends every session; nothing about sessions or their grants survives it. The session ends when the client closes it (HTTP `DELETE` on the endpoint, `endSession()` of the client library), when it expires for inactivity (default 30 minutes, `uzzo.sessions.idle-timeout`), or when the server stops.

The server keeps its own registry of sessions, keyed by the session id, because it cannot attach state to Spring AI's session object. An entry holds what the server knows about the session: the registered agent (if any), its grants, the tool instances and the class loaders of the session, and the time of the last use. A session that has not registered an agent has no grants and no base directory. Tools that receive `DotEnv` can read the registered project base directory as `uzzo.dirs.project`; it is empty when there is no registration and does not itself grant filesystem access. Registering again in the same session replaces the agent, its grants and the tool instances. When a session ends, its entry is removed: grants bound to the session end with it, its tool instances are discarded and its class loaders are closed. Spring AI MCP gives no callback when a session ends, so the server sees the `DELETE` with a servlet filter and expires idle sessions itself (`sandbox/US-000023`); it never relies on the client closing the session.

On first tool use, each session also gets an isolated temporary directory at `uzzo.dirs.tmp`, which its tools can read and write without a grant. When a session ends, its temporary directory and contents are removed.

Every tool call runs in a call context (`sandbox/US-000022`): the session id, the agent id and the call id, kept in an inheritable thread-local. The context is only the pointer; what a session may do is looked up in the registry by its id. The sandbox cannot be given a session when it checks a permission (`SecurityManager.checkPermission` gets only the permission), and one session can have several calls running at once, which is why the call is found through the thread.

## Tool threading model
Server threads (the servlet container's and the Reactor workers behind it) are pooled and reused. That is safe because the call context is set when a tool call starts and cleared when it ends, on the same thread, so a reused thread never carries the context of a previous call.

Tool code is isolated by class loader per session and tool, not by thread discipline. Every session gets its own `ToolClassLoader` for each tool class, created when the session first uses the tool and closed when it ends. The tool classes and their instances, static fields, executors and threads therefore belong to one session and one tool: a static pool created by a tool in session S1 is not the pool of session S2 or of another tool, because each has its own copy of the class. This replaces any rule about not reusing threads. The class loader type stays how the sandbox tells tool code from server code (`tools/US-000002`).

At startup the server scans the jars once to discover tool classes and their `@Tool` methods; it loads the classes without initialising them and without creating instances, with a discovery class loader that is dropped afterwards.

Threads: the SecurityManager does not stop a tool from starting threads of its own (a thread in the tool's own group needs no permission; `DenyByDefaultTest` shows a tool using threads and `CompletableFuture`); controlling threads or thread groups outside its own is denied. What such threads can do is checked like the call's: a thread started by a tool inherits the call context at creation, a thread that outlives its call keeps an ended context (grants limited to that call no longer apply to it), and a pool or static state belongs to the session by the class loader rule above.

Out of reach of every grant: no tool can read or write anything in the server's installation folder (the working directory at startup), `ASK` grants included, so the person is not asked; only `.class` and `.jar` files are read for class loading. Nor can a tool create, change, delete or rename anything in the tools directory (wherever `--uzzo.tools.dir` puts it), or delete or rename a directory that contains it or the installation folder. Paths are compared in canonical form, so `..` and links do not get round it.

Tool grants file: `config/tool-grants.json` (JSON with `//` and `/* */` comments) lists, per tool (`<jar>!<class>`), the `varenv` and `sysprops` names and the `fs` paths it may read (`r`) or read and write (`rw`). Names are exact, each listed once per resource. An `fs` name is an absolute path or starts with `~/` (replaced at startup by the home directory of the user running the server); a trailing `/` makes it a directory, covering everything under it, otherwise it is exactly that file. The `jvm` resource lists only `shutdownHooks`, `setContextClassLoader`, `accessDeclaredMembers`, `modifyThread`, `enableContextClassLoaderOverride` and `processes` (mode `e`; `processes` also needs the session grant `process:e:mvn`, see [The Maven tool](#the-maven-tool)); the `userinfo:r:/` grant is not part of this file. It is read once at startup; a missing file means no grants, and an invalid one (bad JSON, unknown resource or mode, duplicate keys or names, a `*` in a name) stops the server with a message naming the file and the problem. An entry for a tool that no jar holds is only logged as a warning. The grants apply to the tool whose class loader is on the stack, libraries and static initializers included, and need no session: `System.getenv(name)`, `System.getProperty(name)` and, with `rw`, `System.setProperty` and `System.clearProperty` work for the listed names; `System.getenv()`, `System.getProperties()` and `ProcessBuilder.environment()` stay denied. A property written by a tool changes for the whole JVM and stays changed. The distribution ships the file with a commented example and no grants.

Agent grants: an agent requests access when it registers, through the registration tool or `POST /uzzo/register` on its MCP session (the client library's `registerAgent` wraps it). Grants are written `resource:mode:target`: `fs:r:<absolute directory>` or `fs:rw:<absolute directory>`, `http:<mode>:/` or `https:<mode>:/` (mode `r`, `w` or `rw`), `userinfo:r:/` for looking up the user and group that own files (`RuntimePermission accessUserInformation`, for example what JGit needs), and `process:e:mvn` for Maven builds (see [The Maven tool](#the-maven-tool)). The dialog describes `userinfo:r:/` as "Look up the user and group that own files" and warns "The tool can learn the names of the users and groups that own files. It does not give access to the files." To request it, include `userinfo:r:/` in the grants list; any other mode, target or spelling is refused with an error naming the grant before the person is asked. It gives names only: reading a file still needs an `fs` grant. The person decides each grant with its own lifetime, and an `ASK` grant asks again when a tool call uses it. With two or more grants the dialog has a *Default* choice on top and each grant a checked *Default* box: the grants that follow the default get its choice (*Ask me every time* at first), and unchecking the box lets the person set another choice for that grant only (`server/US-000047`).

Asking at the time of use: a grant the person set to *ask me every time* (`ASK`) is kept for the session but allows nothing by itself. The first time a tool call uses it, the sandbox pauses the tool's thread, asks the person (the dialog names the agent, the tool and what it wants) and remembers the answer until the call ends, so one call is asked once per grant and the next call asks again. A thread with no call context (such as the redirects of `HttpClient`) is never asked: it is denied.

Renewing an expired grant: a timed grant (`DURATION`) whose time is over allows nothing, but while its session is still active the next tool call that needs it makes the sandbox ask the person again, with the same choices as the registration dialog (*Don't Allow*, *Ask me every time*, *This session*, *For 5 minutes*, *For 30 minutes*, *For 1 hour*, *For 8 hours*, *For 24 hours*); the choice replaces the expired grant (`sandbox/US-000046`). When the session ends or idles out, all its grants are lost and nobody is asked.

What this does not isolate: state shared through the JDK or the server (for example the common fork-join pool or other JDK-wide statics) stays shared. Which server classes a tool can see through the parent class loader is an open point (class visibility whitelist).

## Documentation & Source of Truth (`uzz/`)

All authoritative project definitions, standards, requirements, and user stories live in the `uzz/` knowledge base:

- **Project Overview**: [`uzz/project/overview.md`](uzz/project/overview.md)  
- **Development Framework**: [`uzz/project/development_framework.md`](uzz/project/development_framework.md)  
- **Coding Standard**: [`uzz/project/coding_standard.md`](uzz/project/coding_standard.md)  
- **Project Scope**: [`uzz/stories/scope.md`](uzz/stories/scope.md)  
- **Authoritative Actors / Users**: [`uzz/stories/users.md`](uzz/stories/users.md)  
- **Stories Backlog Index**: [`uzz/stories/index.md`](uzz/stories/index.md)

## Maven artifacts

The server and client library are built and installed as separate Maven artifacts:

```sh
mvn install                                  # build and install uzzo-mcp-server
mvn -f client/pom.xml install                # build and install uzzo-mcp-client
```

Use the client library from another Maven project:

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>uzzo-mcp-client</artifactId>
    <version>${uzzo-mcp.version}</version>
</dependency>
```

Set `uzzo-mcp.version` to the release or snapshot version being used. See [docs/client-library.md](docs/client-library.md) for usage.

## The Maven tool

> **Warning: Maven builds run outside the sandbox.** Once started, Maven and everything it runs (plugins, extensions, tests and the processes they start) are a separate process that the `SecurityManager` cannot restrict. They can do anything the user running the server can do on this computer, with the full environment of the server, no timeout and any goals. Enable it only for agents and projects you trust.

The `Maven` tool (`MavenTools` of uzzo-llm, shipped in `tools/uzzo-llm-tools.jar`) runs Maven in the agent's base directory with the arguments the model gives (for example `["clean", "test"]`), passed as is without a shell. It uses the project's `mvnw` when the base directory has one, otherwise `mvn` from the server's `PATH`, waits for the build to end and returns its stdout, stderr and exit code. No other executable can be started, even with the grants below.

A build needs two approvals, and either alone starts nothing:

1. **The administrator's grants file.** The shipped `config/tool-grants.json` lists the tool:

   ```jsonc
   "uzzo-llm-tools.jar!ste.llm.tools.maven.MavenTools": {
     "jvm": { "e": ["processes"] },
     "varenv": { "r": ["PATH"] }
   }
   ```

   `processes` lets the tool start Maven; `PATH` is read to find `mvn`. Remove the entry to disable Maven builds for every agent.
2. **The person's grant.** The agent requests `process:e:mvn` when it registers, next to its other grants (for example `fs:r:/home/ste/projects/viber`, `process:e:mvn`). The dialog shows it as "Run Maven builds in the project" with the warning above in short. The person decides it like every other grant: *Ask me every time*, *This session* or a fixed time, and it follows the *Default* choice like the others. With *Ask me every time* the person is asked at each call that starts Maven.

When an approval is missing, the call fails with a tool error and the reason, in the server log and in the error the client gets, names what is missing: `Maven builds are not allowed in this session: ` followed by the missing grants-file entry, the missing session grant, or both.

Every build that starts leaves one WARN line in the server log, before the outcome line of the call: `Maven build started outside the sandbox: agent '<name>' (<id>) session <id> base directory <dir> executable <path> arguments [<args>]`. The Maven output is not logged. A denied call logs its denial reason and no such line.

## Run from the distribution package

```
mvn clean package
cd target/uzzo-mcp-server-<version>      # or unpack target/uzzo-mcp-server-<version>.tar.gz
bin/uzzo-mcp                             # random free port, written to the log
bin/uzzo-mcp --server.port=8990          # explicit port
bin/uzzo-mcp --server.address=192.168.1.144  # bind to specific interface (also for mDNS)
bin/uzzo-mcp --help                      # the options (also -h, /h); a wrong option shows them too
```

The package holds `bin/` (launcher), `lib/` (server jar), `config/` (`application.properties`, optional `uzzo-mcp.conf` with JVM options), `tools/` (tool jars) and `log/`. The MCP endpoint is `http://localhost:<port>/mcp`. `bin/dbg uzzo-mcp` starts the server with a debugger port (5005) open. The package ships `tools/demo-tools.jar` with the `GetPublicAddress` demo tool.

### Binding to a specific network interface

When the machine has multiple network interfaces (e.g. Wi-Fi, Docker bridges, VPN), the server binds to `0.0.0.0` by default and mDNS auto-detects an interface. If mDNS advertises the wrong IP, bind to the desired interface:

```
bin/uzzo-mcp --server.address=192.168.1.144
```

This sets both the HTTP server bind address and the mDNS advertisement interface. The same option works in `config/application.properties` (`server.address=192.168.1.144`) or as a JVM option (`-Dserver.address=192.168.1.144`).

## Try it with curl

The `scripts/` directory holds a small collection of `curl` scripts (`jq` is used to format the output when installed):

```
bin/uzzo-mcp --server.port=8990       # in the package directory
scripts/roundtrip.sh                  # initialize, list the tools, call GetPublicAddress
```

or one step at a time: `scripts/initialize.sh`, `scripts/list-tools.sh`, `scripts/call-tool.sh <tool> [json arguments]`. The endpoint is `UZZO_MCP_URL` (default `http://localhost:8990/mcp`). For now `GetPublicAddress` reads the public IP address from the internet, since the sandbox that blocks it is not in place yet.
