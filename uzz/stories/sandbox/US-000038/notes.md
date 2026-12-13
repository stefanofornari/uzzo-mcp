# Notes — sandbox/US-000038

- **Where the rule sits:** `ProtectedPaths` holds the canonical installation folder and tools directory. `SandboxSecurityManager.grantedToTheAgent` asks it before looking at any grant, so a grant (and the dialog of an `ASK` grant) is never reached for a protected path. Reading `.class` and `.jar` files for class loading is decided earlier (`readsClassPathFile`), which is the one exception.
- **Rules by access:** anything under the installation folder is denied. Otherwise only writing and deleting (also what a rename needs) is denied, for the tools directory, its parents and the parents of the installation folder.
- **Folders come from startup:** `ToolsConfiguration` publishes the working directory and `uzzo.tools.dir` through `ActiveGrants.protect`, before the jars are loaded. `ActiveGrants.clear()` also clears them, so tests do not leak the rule.
- **Reason of a denial:** the `SecurityException` names the file permission, hence the path; the client only gets the generic message (`transport/US-000007`).
