# UzzoMCP Server

A standalone **Java 21** Model Context Protocol (MCP) server built with **Spring Boot**, **Spring AI MCP**, and **Maven**. UzzoMCP exposes MCP tools over **Streamable HTTP** and executes them under a custom JVM `SecurityManager` (`-Djava.security.manager=allow`) to enforce strict resource access boundaries.

## High-Level Overview

- **Transport & MCP Protocol**: Exposes a persistent MCP endpoint over Streamable HTTP via Spring AI MCP (compatible with clients such as LangChain4j `StreamableHttpMcpTransport`), using default Spring network binding and no HTTP authentication in v1.  
- **Security & Sandboxing**: Enforces deny-by-default resource policies through a custom JVM `SecurityManager` on Java 21—blocking network access, external process execution (`exec`), JVM exit, and system property changes, while confining filesystem access strictly to configured allowed root directories (blocking path traversal and outside-pointing links).  
- **Tools**: Registers and exposes file system MCP tools through Spring AI MCP under active resource policy enforcement.

## Documentation & Source of Truth (`uzz/`)

All authoritative project definitions, standards, requirements, and user stories live in the `uzz/` knowledge base:

- **Project Overview**: [`uzz/project/overview.md`](uzz/project/overview.md)  
- **Development Framework**: [`uzz/project/development_framework.md`](uzz/project/development_framework.md)  
- **Coding Standard**: [`uzz/project/coding_standard.md`](uzz/project/coding_standard.md)  
- **Project Scope**: [`uzz/stories/scope.md`](uzz/stories/scope.md)  
- **Authoritative Actors / Users**: [`uzz/stories/users.md`](uzz/stories/users.md)  
- **Stories Backlog Index**: [`uzz/stories/index.md`](uzz/stories/index.md)

## Run from the distribution package

```
mvn clean package
cd target/uzzo-mcp-server-<version>      # or unpack target/uzzo-mcp-server-<version>.tar.gz
bin/uzzo-mcp                             # random free port, written to the log
bin/uzzo-mcp --server.port=8990          # explicit port
bin/uzzo-mcp --help                      # the options (also -h, /h); a wrong option shows them too
```

The package holds `bin/` (launcher), `lib/` (server jar), `config/` (`application.properties`, optional `uzzo-mcp.conf` with JVM options), `tools/` (tool jars) and `log/`. The MCP endpoint is `http://localhost:<port>/mcp`. `bin/dbg uzzo-mcp` starts the server with a debugger port (5005) open. The package ships `tools/demo-tools.jar` with the `GetPublicAddress` demo tool.

## Try it with curl

The `scripts/` directory holds a small collection of `curl` scripts (`jq` is used to format the output when installed):

```
bin/uzzo-mcp --server.port=8990       # in the package directory
scripts/roundtrip.sh                  # initialize, list the tools, call GetPublicAddress
```

or one step at a time: `scripts/initialize.sh`, `scripts/list-tools.sh`, `scripts/call-tool.sh <tool> [json arguments]`. The endpoint is `UZZO_MCP_URL` (default `http://localhost:8990/mcp`). For now `GetPublicAddress` reads the public IP address from the internet, since the sandbox that blocks it is not in place yet.
