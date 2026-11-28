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