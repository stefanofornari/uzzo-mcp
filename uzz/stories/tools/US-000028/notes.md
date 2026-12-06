# Notes — tools/US-000028

1. `lazyjava-core` 0.0.3 (`com.github.stefanofornari:lazyjava-core`) is the first release with `DotEnv`/`DefaultDotEnv`. `ToolsDotEnv` extends `DefaultDotEnv`: the protected constructor keeps only the names under `uzzo.tools.` in the snapshot, and `get(name)` looks up `uzzo.tools.<name>`, so a tool cannot name anything outside the prefix, whatever it passes.
2. It is a bean created at startup (`ToolsConfiguration.toolsDotEnv`), when no tool is on the stack, so the sources are read with the permissions of the server; the tools only call `get` on the snapshot. A missing file named by `-Dlazyjava.dotenv` stops the startup with the library's `IllegalArgumentException`.
3. Precedence, `.env` files and the explicit file are the library's (see `uzz/library/lazyjava/dotenv.md`) and are tested there; the tests here cover the prefix.
