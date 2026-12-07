# Notes — tools/US-000036

- The session registry creates the temporary directory lazily when the first session tool instance is created. It is removed when the session ends or expires.
- The directory is tracked with the session registry so the sandbox can allow read and write operations only for the current session's directory, without turning it into an agent grant.
- The session DotEnv overlay exposes the directory as `uzzo.dirs.tmp`; a call without an MCP session gets an empty value.
