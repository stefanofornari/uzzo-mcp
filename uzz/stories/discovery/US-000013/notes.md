# Notes — discovery/US-000013

## Verification status
Not run (no Maven Central here). To run: `mvn clean test` (`ClientLibraryIsolationTest`), then `mvn clean package` and check by hand:
- `unzip -l target/uzzo-mcp-server-*-client.jar` lists only `com/uzzomcp/client/**`;
- the repackaged server jar (`unzip -l target/uzzo-mcp-server-*.jar | grep com/uzzomcp/client`) lists none;
- the package has `client/uzzo-mcp-client-<version>.jar` and `docs/client-library.md`.

## Decisions
- The client jar is a third Assembly output (`make-client`, descriptor `client.xml`), like `demo-tools.jar`; the server jar excludes `com/uzzomcp/client/**` in the jar plugin, so client classes are in no other jar.
- In the package the client jar is in `client/`, not `lib/`: the launcher takes the server jar from `lib/uzzo-mcp-server-*.jar`.
- The jar carries no dependency information. Its dependencies are listed in `docs/client-library.md` (JmDNS now; the LangChain4j MCP client when `discovery/US-000016` adds it). They are not Maven-transitive because the jar is not published to a repository.
- The isolation test loads every class of `com.uzzomcp.client` with a class loader that refuses `org.springframework.*`, `com.uzzomcp.server.*` and `com.uzzomcp.demo.*`.
