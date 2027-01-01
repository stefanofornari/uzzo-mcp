# sandbox/US-000054 — Notes

## Plan
- `ToolGrants`: `processes` (`ToolGrants.PROCESSES`) joins the `jvm` operations; names outside the grants catalogue (`uzz/stories/scope.md`) are still refused.
- `MavenExecutables` (sandbox): which executables are the Maven of a session: `mvnw` whose parent is the agent's base directory, or `mvn` whose parent is a directory of the server's `PATH`. Published through `ActiveGrants.useMavenExecutables`, wired in `ToolsConfiguration` from `AgentRegistration.agent(session)`; tests inject their own `PATH` and base directory.
- `SandboxSecurityManager`:
  - a `FilePermission` with only `read`/`execute` on the Maven of the call's session is allowed when every tool on the stack is listed with `jvm e processes` and the session holds an active `process:e:mvn` (`findMatching`: no ASK, the grant is SESSION only);
  - `readFileDescriptor`/`writeFileDescriptor` are allowed under the same two approvals, only while `java.lang.ProcessImpl` is on the stack (the JDK connecting the pipes of the child, never the tool directly);
  - a denied check on a Maven executable gets a reason appended: the missing grants-file entry, the missing session grant, or both. It is the reason of the tool call log (`server/US-000020`).

## Decisions
- The JDK never checks a `processes` permission: starting a process is `FilePermission <exe> execute` (`ProcessBuilder.start`, `Files.isExecutable`), and `MavenTools` first reads the file (`Files.isRegularFile`). So the grants-file name `processes` is judged on those file checks, not as a `RuntimePermission`.
- Paths are compared absolute and normalized, not canonical: the JDK checks the string it is given, and a `mvn` on the `PATH` is commonly a symlink into a Maven installation. The `PATH` is the server's, which the administrator controls.
- The first denied check of a build is the `read` of the executable, not `execute`, so the reason is added to reads of a Maven executable too.
- No call context, no build: without a context there is no session to hold `process:e:mvn`.

## Tests
- `sandbox/MavenProcessTest`: scripts named `mvn`/`mvnw` started by test tools (both approvals, wrapper, each missing approval and both, other executables, wrapper outside the base directory, another session, `processes` opens nothing else).
- `tools/MavenToolsTest`: the real `MavenTools` of `uzzo-llm-tools.jar`; needs `mvn` on the `PATH` of the test run.
- `sandbox/ToolGrantsTest`: `processes` accepted, `accessUserInformation` still refused.
- The first process the JVM starts creates the JDK's process reaper thread (`InnocuousThread`, from `ProcessImpl` → `ProcessHandleImpl.completion`), which asks for `enableContextClassLoaderOverride`. It is allowed with the pipe permissions, under the same rule. It showed only in the full suite, where the build test was the first process of the JVM.
- The reason of a denied Maven check names the missing approval, not the file: `Maven builds are not allowed in this session: <what is missing>`. `MavenTools` looks for `mvn` in each directory of the `PATH` in order, so without the approvals the first check denied is a lookup such as `~/.kimi-code/bin/mvn` that does not even exist, and naming it misled (found testing with an agent that did not request `process:e:mvn`).
