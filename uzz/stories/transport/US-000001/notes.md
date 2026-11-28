# Notes — transport/US-000001

## Verification status
Written without compiling or running the tests. The sandbox could not reach Maven Central (proxy 403) and only has JDK 21. The only check done was compiling the test and application classes against minimal stand-in types, which covers syntax and the JDK HTTP client usage but not the Spring, JUnit or AssertJ APIs. The story stays `WIP` until `mvn test` passes on JDK 21.

## Decisions
- The tests send plain JSON-RPC with the JDK `HttpClient` instead of using the MCP SDK client. The SDK docs mix 1.x and 2.x, and its package layout could not be checked.
- Assertions are substring checks on the response body, which avoids a dependency on Jackson 2 versus 3.
- The port comes from `${local.server.port}` through `@Value`, to avoid the `@LocalServerPort` package change in Spring Boot 4.
- The `STREAMABLE` protocol is stateful, so the tests open a session: `initialize`, then `notifications/initialized` carrying `Mcp-Session-Id`.
- For the malformed request the test accepts any 4xx; the exact status and body were not confirmed from the docs.
- `spring.ai.mcp.server.version` is filled from the pom version (`@project.version@`).

## What to check on the first run
1. The server declares the tools capability even with no tool registered, so `tools/list` returns `"tools":[]` instead of method-not-found.
2. The session header name and the status returned for `notifications/initialized` (expected 2xx).
3. The status returned for the malformed body.
