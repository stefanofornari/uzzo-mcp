# Notes — transport/US-000007

## Verification status
Verified by the user: the tests pass and the logs are as expected.

## Decisions
- `JarToolCallback` throws `IllegalStateException("Tool <name>: execution denied by the server's security policy: <message>")` or `"Tool <name>: execution failed: <message>"`. Revised: the one-line message of the failure (max 500 characters) is sent so the agent can act on it; the exception class and the stack trace are never sent. The original exception stays as the cause (server side).
- A call is a denial when a `SecurityException` is anywhere in the cause chain, since a tool may wrap it.
- The reason (permission, exception class and message) is for the log: `server/US-000020`.
