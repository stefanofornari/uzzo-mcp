# server/US-000056 — Notes

## Plan
- `sandbox/MavenBuildLog`: writes the WARN line `Maven build started outside the sandbox: agent '<name>' (<id>) session <id> base directory <dir> executable <path> arguments [<args>]`; the arguments are the `arguments` list of the call, joined by spaces, and line breaks are flattened so the line stays one line.
- `SandboxSecurityManager`: writes it when it allows the `execute` check of the session's Maven with `ProcessBuilder.start` on the stack, the last check before the process is forked.
- `CallContext`: carries the raw JSON arguments of the call (new `begin` overload); `JarToolCallback` passes them.

## Decisions
- The warning is written by the sandbox, not by the tool or the callback: only there is it known that the build actually starts. `Files.isExecutable` also checks `execute`, so the `ProcessBuilder.start` frame tells the real start apart: one warning per start.
- A denied call never reaches that point, so it logs only its denial reason (`sandbox/US-000054`); the outcome line of `server/US-000020` follows the warning, unchanged, and the Maven output is not logged.
- The arguments come from the call context rather than from the process command, which the security manager cannot see; they are what the tool passes to Maven as is.

## Tests
- `tools/MavenToolsTest`: a build (`clean test`, with a fake `mvnw`) leaves one WARN line with the agent name and id, the session, the base directory, the arguments and "outside the sandbox", before the outcome line; a call without `process:e:mvn` leaves no warning and its denial reason.
