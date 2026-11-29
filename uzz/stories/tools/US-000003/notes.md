# Notes — tools/US-000003

## Verification status
Not run with JUnit (no Maven Central here). The tool was compiled and run against a local HTTP server with a stand-in annotation type, with the same cases as `GetPublicAddressTest`. The story stays `WIP` until `mvn clean test` passes.

## Decisions
- The tool was first `GetCurrentTime`, reading the time from `worldtimeapi.org`; there is no established, stable public time service, so it became `GetPublicAddress`, which reads the public IP address of the network. Story and tool ids are unchanged.
- Source is `com.uzzomcp.demo.GetPublicAddress`, in the single module but excluded from the server jar by the jar plugin and packed alone in `demo-tools.jar` (`tools/US-000009`).
- The tool method is `getPublicAddress()` with `@Tool(name = "GetPublicAddress")`, so the Java method keeps the usual naming.
- Default URL: `https://api.ipify.org`, which answers with the caller's address as plain text. The URL is injectable through a package-private constructor for tests.
- The body, trimmed, must be an IPv4 literal (four numbers up to 255) or an IPv6 literal (hex digits, colons and dots, with a colon); anything else, an error status or an empty body is an "unexpected response". The check never resolves a name. An I/O failure is "unreachable" and names the URL. No made-up address is ever returned.
