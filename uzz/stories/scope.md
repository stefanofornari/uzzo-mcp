# Project Name: UzzoMCP Server
**Version:** 0.0.0-SNAPSHOT

## Overall Description
A standalone Java 21 MCP (Model Context Protocol) server built with Spring Boot, Spring AI MCP, and Maven. The server exposes MCP tools over Streamable HTTP (no `stdio` or custom raw socket transport) and executes tools under a custom JVM `SecurityManager` to enforce strict resource access boundaries.

Functional domains:
- **Transport & MCP Protocol**: Exposes the MCP server endpoint over Streamable HTTP using Spring AI MCP (for clients such as LangChain4j `StreamableHttpMcpTransport`), using default Spring network binding with no HTTP authentication in v1. A tool failure, including a policy denial, is reported to the client as an MCP tool error (never as a transport error and never with a stack trace).
- **Security & Sandboxing**: The application installs a custom `SecurityManager` as early as possible at startup, before the Spring context is created; `-Djava.security.manager=allow` only permits that installation. Enforcement is based on the code source: the policy is a pass-through (effectively unrestricted) for every class that is part of the server, and the rules apply only to classes loaded from the tools directory (`ProtectionDomain`/code source), whenever such a class is on the call stack. Server, Spring and JDK code are therefore transparent, so the server itself can still listen on its socket, read its own files and exit; no per-thread marking is used. For tool code, non-filesystem resources (network sockets/connections and listeners, external process execution `exec`, JVM exit, and system/JVM property modifications) are denied by default, and filesystem access is confined to the allowed root directories, blocking path traversal and links (symlinks/junctions) that resolve outside them. The allowed roots are read through a roots provider. A persistent configuration repository (most likely a database) and an API to manage it will be scoped separately; until then v1 uses a simple Spring configuration property, and when no root is configured all filesystem access by tools is denied while the server still starts. Denied operations are logged server-side.
- **Tools**: Registers and exposes simple file system MCP tools through Spring AI MCP. Tools are packaged as jars dropped in a tools directory (default `./tools`), outside the server's own classpath, which is how the policy identifies them. A tool is a class with methods annotated as LangChain4j tools (`@Tool`); the server scans the jars at startup, discovers these classes and registers their tools through Spring AI MCP. The file system tools provided out of the box (implementation to be provided by the user as such a jar) are not read-only by design: what they may do is limited only by the security policy. The first tool is `GetCurrentTime`, which reads the current time from an external internet URL; since tools have no network access in v1, it exists to prove that the policy blocks it. It is delivered in a separate `demo-tools.jar`, built with the Maven Assembly plugin and shipped as `tools/demo-tools.jar` in the final package.

## In-Scope Capabilities
* **Transport & MCP Protocol**:
  - [ ] Clean Maven + Spring Boot + Spring AI MCP server project setup (executable jar)
  - [ ] Streamable HTTP MCP transport endpoint (default Spring binding; no custom address binding or HTTP authentication)
  - [ ] Tool failures, including policy denials, returned to the MCP client as tool errors without stack traces
* **Security & Sandboxing**:
  - [ ] Custom `SecurityManager` installed by the application as early as possible at startup on Java 21 (`-Djava.security.manager=allow`)
  - [ ] Server refuses to start when the `SecurityManager` cannot be installed, so it never runs unsandboxed
  - [ ] Code-source-based enforcement: pass-through for all server classes; the rules apply only to classes loaded from the tools directory while on the call stack
  - [ ] Deny-by-default for tool code on non-filesystem resources (network connections/listeners, external process execution `exec`, JVM exit, and system property changes)
  - [ ] Tool filesystem access confined strictly to the allowed root directories, blocking path traversal and links resolving outside them
  - [ ] Allowed roots obtained through a roots provider, with a Spring configuration property as the v1 implementation; no configured root means all tool filesystem access is denied and the server still starts
  - [ ] Denied operations logged server-side
* **Tools**:
  - [ ] Tool registration and invocation wired through Spring AI MCP
  - [ ] Tool jars loaded at startup from the tools directory (default `./tools`, overridable by configuration)
  - [ ] Tool discovery by scanning the jars for classes with LangChain4j `@Tool`-annotated methods, registered through Spring AI MCP
  - [ ] Simple file system tools provided out of the box (user-provided implementation, delivered as a tool jar), including ones that modify files, restricted only by the security policy
  - [ ] `GetCurrentTime` tool (user-provided implementation, delivered as a tool jar) that reads the current time from an external internet URL and whose network access must be blocked by the policy
  - [ ] Final package built with the Maven Assembly plugin, shipping `tools/demo-tools.jar` (a separate jar holding the `GetCurrentTime` demo tool) next to the server

## Out-of-Scope / Future Enhancements
* `stdio` transport support (explicitly dropped in favor of Streamable HTTP)
* Raw TCP/Unix socket custom framing protocol
* Custom network address binding configuration
* HTTP/endpoint authentication (e.g., Spring Security, OAuth2, API keys); v1 runs unauthenticated on the default Spring binding while exposing file system tools (including writes inside the allowed roots), which is an accepted risk for trusted networks only
* Persistent configuration repository for the allowed roots (most likely a database) and the API to manage it: to be scoped separately
* Network access, external process execution (`exec`), or database access for tools in v1
* Adding, removing or reloading tool jars while the server runs (a restart picks up changes)
* Per-tool or per-client policies (a single policy applies to all tools)
* Running on Java 24 or later: the `SecurityManager` is permanently disabled from JDK 24 (the project targets Java 21 LTS), so a replacement sandbox is a separate effort

## Technical Context & Infrastructure
* **Development Toolchain**: Java 21 (LTS) + Maven + Spring Boot 4.2 + Spring AI 2.1 (`spring-ai-starter-mcp-server-webmvc`) + LangChain4j (`@Tool` annotation for tool discovery) + Maven Assembly plugin (final package with `tools/demo-tools.jar`)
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
* roots-provider
* tools-directory
* langchain4j
* packaging
* demo-tools
