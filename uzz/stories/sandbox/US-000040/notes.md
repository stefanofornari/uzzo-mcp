# Notes — sandbox/US-000040

- **Where:** `SandboxSecurityManager.grantedByTheGrantsFile`, the first step of `alwaysAllowed`. It maps `getenv.<name>` to `varenv` and a `PropertyPermission` to `sysprops` (an action containing `write` needs `rw`, otherwise `r`), and asks the `ToolGrants` that `ToolsConfiguration` publishes through `ActiveGrants.useToolGrants`. Until they are published, or when the file is missing, nothing is granted.
- **Which tool:** every tool-code class on the stack is looked up by `ToolClassLoader.tool()`, with no session or call context; if tools call each other, each of them must be granted. A loader with no tool (the discovery scan) is never granted. A check that is restricted only because of the access context (`HttpClient` threads) finds no tool on the stack and stays denied.
- **What stays denied:** `getenv()`, `ProcessBuilder.environment()`, `getProperties()` and `setProperties` ask for the name `*`, which the file cannot list (names with `*` are refused in `sandbox/US-000039`), so they need no rule of their own.
- **Class loading:** `ToolGrants.preload()` makes the manager's class loading happen before it is installed, like the other helpers.
