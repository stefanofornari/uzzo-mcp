# Project Overview

## Identity

- **Name**: UzzoMCP Server  
- **Version**: 0.0.0-SNAPSHOT  
- **Summary**: Standalone Java 21 MCP (Model Context Protocol) server built with Spring Boot, Spring AI MCP, and Maven that exposes tools over Streamable HTTP and executes them under a custom JVM `SecurityManager` (`-Djava.security.manager=allow`) to enforce strict resource access boundaries.

## Architecture

UzzoMCP Server is structured around four primary functional domains:

- **Transport & MCP Protocol**: Exposes the MCP server endpoint over Streamable HTTP using Spring AI MCP (compatible with clients such as LangChain4j `StreamableHttpMcpTransport`), using default Spring address binding and no HTTP authentication in v1. The port is Spring's `server.port`; with none given, a random free port is used. The port in use is advertised on UDP with mDNS/DNS-SD (`_mcp._tcp.local.`) so clients can find the server. Legacy `stdio` and custom raw socket transports are excluded.  
- **Security & Sandboxing**: Enforces resource access policies via a custom JVM `SecurityManager` on Java 21 (`-Djava.security.manager=allow`). By default, non-filesystem resources (network sockets/connections, external process execution `exec`, JVM exit, and access to system properties and environment variables not listed for the tool in `config/tool-grants.json`) are denied, and filesystem access is strictly confined to configured allowed root directory/directories—blocking path traversal and links (such as symlinks/junctions) that resolve outside the allowed roots. Enforcement is code-source based: classes loaded from the tools directory (tool jars) are restricted whenever they are on the call stack, while the server's own classes are unrestricted. The allowed roots come from a roots provider (a configuration repository and API will be scoped separately).  
- **Tools**: Registers and exposes simple file system MCP tools through Spring AI MCP. Tools are LangChain4j `@Tool`-annotated classes packaged in jars dropped in the tools directory (default `./tools`), discovered at startup and executed under the active resource access policy boundaries.
- **Discovery & Client Library**: A Spring-free client jar, built from the same module as a separate assembly, that discovers servers advertised over mDNS/DNS-SD and builds a LangChain4j MCP client and a LangChain4j `ToolProvider` (for use with `AiServices`) from a discovered server or an explicit URL.

### Keywords

- project  
- overview  
- architecture  
- uzzomcp  
- spring-ai  
- mcp  
- security-manager