# Notes — transport/US-000007

## Verification status
Not run in JUnit (no Maven Central here). Checked in the source of Spring AI 2.1.0 (`McpToolUtils`): an exception thrown by a `ToolCallback` becomes a `CallToolResult` with `isError=true` whose text is `e.getMessage()`. So the message of the exception thrown by `JarToolCallback` is exactly what the client reads. A real-JDK harness (stand-in Spring types, manager installed) showed the generic messages for a denied and a failed tool and the cause kept on the exception. Tests to run: `ToolCallLoggerTest`, `ToolJarLoaderTest`, `ServerUnderSandboxTest.denied_and_failed_calls_come_back_as_tool_errors_and_the_session_survives`.

## Decisions
- `JarToolCallback` throws `IllegalStateException("Tool <name>: execution denied by the server's security policy")` or `"Tool <name>: execution failed"`. The original exception stays as the cause (server side) and is never sent.
- A call is a denial when a `SecurityException` is anywhere in the cause chain, since a tool may wrap it.
- The reason (permission, exception class and message) is for the log: `server/US-000020`.
