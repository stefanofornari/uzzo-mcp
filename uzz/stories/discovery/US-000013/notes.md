# Notes — discovery/US-000013

## Verification status
Verified by the user: the isolation test passes and the built client jar was checked by hand.

## Decisions
- The client jar is a third Assembly output (`make-client`, descriptor `client.xml`), like `demo-tools.jar`; the server jar excludes `ste/uzzo/mcp/client/**` in the jar plugin, so client classes are in no other jar.
- In the package the client jar is in `client/`, not `lib/`: the launcher takes the server jar from `lib/uzzo-mcp-server-*.jar`.
- The jar carries no dependency information. Its dependencies are listed in `docs/client-library.md` (JmDNS now; the LangChain4j MCP client when `discovery/US-000016` adds it). They are not Maven-transitive because the jar is not published to a repository.
- The isolation test loads every class of `ste.uzzo.mcp.client` with a class loader that refuses `org.springframework.*`, `ste.uzzo.mcp.server.*` and `ste.uzzo.mcp.demo.*`.
