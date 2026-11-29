# Notes — sandbox/US-000004

## Verification status
Verified by the author on JDK 21: the tests pass. The story is `DONE`.

## Decisions
- The manager is installed in `start`, after the command line is accepted and before `SpringApplication.run`, so `--help` and a wrong option work without the flag, while no Spring context, and so no tool jar, exists before the sandbox. `ServerStarter` holds this order and is tested.
- `SandboxSecurityManager` allows everything for now; the rules arrive with `sandbox/US-000005` and `sandbox/US-000006`.
- `SandboxInstaller` fails with `SandboxInstallationException` when `System.setSecurityManager` throws `UnsupportedOperationException` (flag missing or `disallow`; Java 24 and later always) or `SecurityException`. `main` prints the message, without a stack trace, and exits with status 1. Installing when our manager is already in place does nothing.
- "Flag missing" is verified for real by `StartWithoutSecurityManagerFlagTest`, which runs `UzzoMcpApplication` in a child JVM without the flag and expects a non-zero exit, the flag in the message, and no `Tomcat started`.
- Tests that start the application directly (`SpringApplication.run`) do not go through `main`, so they run without the manager; the installer tests install and remove it themselves.
- The JVM prints its own warnings on stderr when the manager is installed ("A terminally deprecated method in java.lang.System has been called"); they cannot be turned off.
