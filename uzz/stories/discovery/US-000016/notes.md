# Notes — discovery/US-000016

## Verification status
Verified by the user: the whole suite passes (the multicast tests ran on a machine with multicast).

## Decisions
- `langchain4j-mcp` `1.10.0-beta18` is a `provided` dependency: on the classpath for the client classes and the tests, not in the server jar. `StreamableHttpMcpTransport` exists from 1.4.0, so `langchain4j-core` (the `@Tool` annotation of the server) moved from 1.0.0 to 1.10.0 to match the MCP module. If Maven reports a conflict (Jackson, `langchain4j`), that is the place to look first.
- `McpClients.connect(...)` sets `autoHealthCheck(false)` and creates no reconnection of its own. LangChain4j's transport still has an internal retry after a transport failure; it stops when the client is closed.
- A failed connection is a `ServerConnectionException` naming the URL; an invalid or non-http URL is rejected the same way.
- Without discovery nothing touches the network except the connection itself.
