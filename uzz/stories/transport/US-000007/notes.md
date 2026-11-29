# Notes — transport/US-000007

## Verification status
Verified by the user: the tests pass and the logs are as expected.

## Decisions
- `JarToolCallback` throws `IllegalStateException("Tool <name>: execution denied by the server's security policy")` or `"Tool <name>: execution failed"`. The original exception stays as the cause (server side) and is never sent.
- A call is a denial when a `SecurityException` is anywhere in the cause chain, since a tool may wrap it.
- The reason (permission, exception class and message) is for the log: `server/US-000020`.
