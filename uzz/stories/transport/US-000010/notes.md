# Notes — transport/US-000010

## Verification status
The code was first written without compiling or running it. The author then ran `mvn clean test` on JDK 21: 7 tests pass (4 new, 3 of `transport/US-000001`), so the story is `DONE`.

## Decisions
- The default is `server.port=0` in `application.properties`; an explicit `--server.port` overrides it, so no custom option parsing.
- The tests start the real application with `SpringApplication.run` and the command-line arguments, instead of `@SpringBootTest`, because `RANDOM_PORT` would hide whether the default itself is random.
- The port is read from `local.server.port` and logged by `ServerPortLogger` on `ApplicationReadyEvent`; the log line is `MCP server listening on port N`, which the tests assert and `transport/US-000012` relies on.
- "Port in use" is checked by occupying a port with a `ServerSocket` and expecting the port number in the stack trace of the failure, since the exact exception type was not confirmed.
