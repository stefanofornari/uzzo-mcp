# Notes — tools/US-000003

## Verification status
Not run with JUnit (no Maven Central here). The tool was compiled and run against a local HTTP server with stand-in annotation types: the time is read and returned. The unreachable and unexpected-response cases are covered by tests that have not been run. The story stays `WIP` until `mvn clean test` passes.

## Decisions
- Source is `com.uzzomcp.demo.GetCurrentTime`, in the single module but excluded from the server jar by the jar plugin and packed alone in `demo-tools.jar` (`tools/US-000009`).
- The tool method is `getCurrentTime()` with `@Tool(name = "GetCurrentTime")`, so the Java method keeps the usual naming.
- Default URL: `https://worldtimeapi.org/api/timezone/Etc/UTC`. The tool takes the first ISO-8601 date-time with an offset found in the body, so any service answering with such a timestamp works; the URL is injectable through a package-private constructor for tests.
- A time service answering with an error status, or a body with no valid time, is an "unexpected response"; an I/O failure is "unreachable" and names the URL. No made-up time is ever returned.
