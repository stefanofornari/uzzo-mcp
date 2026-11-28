# Notes — transport/US-000001

## Verification status
The code was first written without compiling or running it (no access to Maven Central from the sandbox). The author then ran the tests on JDK 21 and confirmed they pass, so the story is `DONE`.

## Decisions
- The tests send plain JSON-RPC with the JDK `HttpClient` instead of using the MCP SDK client. The SDK docs mix 1.x and 2.x, and its package layout could not be checked.
- Assertions are substring checks on the response body, which avoids a dependency on Jackson 2 versus 3.
- The port comes from `${local.server.port}` through `@Value`, to avoid the `@LocalServerPort` package change in Spring Boot 4.
- The `STREAMABLE` protocol is stateful, so the tests open a session: `initialize`, then `notifications/initialized` carrying `Mcp-Session-Id`.
- For the malformed request the test accepts any 4xx; the exact status and body were not confirmed from the docs.
- `spring.ai.mcp.server.version` is filled from the pom version (`@project.version@`).
