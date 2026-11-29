# Notes — server/US-000019

## Verification status
Verified by the author on JDK 21: the tests pass and the command line works from the package. The story is `DONE`.

## Decisions
- picocli's default parameter-exception handler prints the usage only when it has no suggestion to print, so `StartupCommand` installs its own: error, then "Possible solutions", then always the usage (both to the error stream, as the story says).
- Only the options given are handed to Spring (`--server.port=N`, `--uzzo.tools.dir=P`). The tools directory has no default in the command, so a value in `config/application.properties` is not overridden by a command-line default. The defaults in the help text are descriptive.
- `/h` is declared as a name of the help option. picocli accepts `--server.port 9000` (space) as well as `=`; the command rebuilds the argument in the `=` form for Spring.
- The execution exception handler rethrows: a failure to start (for example the port in use) is reported by Spring Boot itself, as before. `main` exits only for a non-zero status; a running server keeps the JVM alive.
- The launcher script is unchanged: it forwards its arguments, so `bin/uzzo-mcp --help` works.
