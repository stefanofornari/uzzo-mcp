# Notes — transport/US-000010

## Verification status
Written without compiling or running (Maven Central is still unreachable from the sandbox). The story stays `WIP` until `mvn clean test` passes on JDK 21.

## Decisions
- The default is `server.port=0` in `application.properties`; an explicit `--server.port` overrides it, so no custom option parsing.
- The tests start the real application with `SpringApplication.run` and the command-line arguments, instead of `@SpringBootTest`, because `RANDOM_PORT` would hide whether the default itself is random.
- The port is read from `local.server.port` and logged by `ServerPortLogger` on `ApplicationReadyEvent`; the log line is `MCP server listening on port N`, which the tests assert and `transport/US-000012` relies on.
- "Port in use" is checked by occupying a port with a `ServerSocket` and expecting the port number in the stack trace of the failure, since the exact exception type was not confirmed.

## What to check on the first run
1. `org.springframework.boot.test.system.OutputCaptureExtension` and `CapturedOutput` still exist under that package in Spring Boot 4.2 (they moved in some modularised packages).
2. The log line reaches the captured console output.
3. The port-in-use failure carries the port in its stack trace.
