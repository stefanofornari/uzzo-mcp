# Notes — sandbox/US-000005

## Verification status
The JUnit tests could not be run here (no Maven Central). The manager and the loader were run on the real JDK 21 with a tool jar built apart (see `sandbox/US-000006`): server code listened, connected, resolved and passed `checkExit` while the manager was installed. Not checked: the JUnit/AssertJ code and the whole Spring server under the manager (`ServerUnderSandboxTest`). The story stays `WIP` until `mvn clean test` passes.

## Decisions
- Tool code is recognised by the class loader type: every class defined by a `ToolClassLoader` (one per tool jar, created by `ToolJarLoader`) is restricted whenever it is on the call stack. The loader is created only for jars of the tools directory, so this is the same set as "loaded from the tools directory" without depending on paths or symlinks. The code source of those classes is still the jar (asserted in `ToolJarLoaderTest`).
- The manager is a pass-through for everything else: a rule is looked at only for the permissions it covers, so most checks (properties, files, reflection) return at once, with no stack walk. `ClassValue` caches the per-class answer.
- The check never inspects `doPrivileged` scopes: a tool class anywhere on the stack counts, which is the conservative reading.
- Tests that start the application directly do not install the manager; `ServerUnderSandboxTest` installs it by hand, runs the server, and lists and calls a tool through MCP.

## What to check on the first run
1. `mvn clean test`: `SandboxSecurityManagerTest` (server code cases), `ServerUnderSandboxTest`.
2. `bin/uzzo-mcp` and `scripts/roundtrip.sh` still list the tools (`Echo`-like tools of the demo jar are not blocked; `GetPublicAddress` is, see `sandbox/US-000006`).
