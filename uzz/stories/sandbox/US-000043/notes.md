# Notes — sandbox/US-000043

- **Where:** `ToolGrants` parses the resource `fs` (`path()` validates a name, `~/` is replaced by the home directory given to `load(file, home)`; `load(file)` uses `user.home`) and answers `mayAccessPath(tool, canonicalTarget, write)`. `SandboxSecurityManager.grantedFileByTheGrantsFile` is a step of `alwaysAllowed` for `FilePermission`, after the agent's directory grants.
- **Resolved at startup:** each listed path is resolved with `FileGrant.canonical` when the file is read, so a link in a listed path is followed once and the checks only compare canonical paths. A link created later in the listed path is not followed. Duplicates are detected on the absolute path before resolving, so the answer does not depend on the disk.
- **Cheap when unused:** `ToolGrants.listsPaths()` is false when no entry lists a path, and the manager returns before canonicalising anything.
- **Same stack rule as `US-000040`:** `everyToolOnTheStackIsGranted` is shared by the property, variable, hook and file checks.
- **Tilde is strict:** `~` is accepted only as the start of `~/`, so a real file name that contains `~` (such as `notes.txt~`) cannot be listed; revisit if that is needed.
