# Notes — sandbox/US-000004

## Verification status
The JUnit tests could not be run here (no Maven Central). The sandbox classes compile and were run on the real JDK 21 with a small main: with `-Djava.security.manager=allow` the manager is installed (and installing again keeps it, file and property access still work, and it can be removed); without the flag, and with `=disallow`, the installer refuses with the message naming the flag. Not checked: the JUnit/AssertJ code, `ServerStarter` and `main` against Spring, and `StartWithoutSecurityManagerFlagTest`, which starts the real application in a second JVM. The story stays `WIP` until `mvn clean test` passes.

## Decisions
- The manager is installed in `start`, after the command line is accepted and before `SpringApplication.run`, so `--help` and a wrong option work without the flag, while no Spring context, and so no tool jar, exists before the sandbox. `ServerStarter` holds this order and is tested.
- `SandboxSecurityManager` allows everything for now; the rules arrive with `sandbox/US-000005` and `sandbox/US-000006`.
- `SandboxInstaller` fails with `SandboxInstallationException` when `System.setSecurityManager` throws `UnsupportedOperationException` (flag missing or `disallow`; Java 24 and later always) or `SecurityException`. `main` prints the message, without a stack trace, and exits with status 1. Installing when our manager is already in place does nothing.
- "Flag missing" is verified for real by `StartWithoutSecurityManagerFlagTest`, which runs `UzzoMcpApplication` in a child JVM without the flag and expects a non-zero exit, the flag in the message, and no `Tomcat started`.
- Tests that start the application directly (`SpringApplication.run`) do not go through `main`, so they run without the manager; the installer tests install and remove it themselves.
- The JVM prints its own warnings on stderr when the manager is installed ("A terminally deprecated method in java.lang.System has been called"); they cannot be turned off.

## What to check on the first run
1. `mvn clean test`: `SandboxInstallerTest` (5), `ServerStarterTest` (2), `StartWithoutSecurityManagerFlagTest` (1; takes a couple of seconds) and all the earlier tests.
2. `bin/uzzo-mcp` still starts the server and `scripts/roundtrip.sh` still works.
3. `java -jar lib/uzzo-mcp-server-*.jar` (no flag) prints the refusal message and exits with status 1.
