# Notes — server/US-000020

## Verification status
Verified by the user: the tests pass and the logs are as expected.

## Decisions
- Logged by `ToolCallLogger`, called from `JarToolCallback.call`, so it sees the outcome before the message is made generic for the client.
- The reason of a denial is the message of the `SecurityException` thrown by the manager (`Denied <permission>`). Every new denial rule must throw a `SecurityException` with such a message; the jar is not part of the reason for now.
- The reason is folded to one line and cut at 500 characters. No stack trace is logged.
- Calls run in parallel interleave their entries; each entry names the tool, and there is no call id yet.
