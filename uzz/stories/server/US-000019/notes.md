# Notes — server/US-000019

## Verification status
The JUnit tests could not be run here (no Maven Central). The command class was compiled against the real picocli 4.7.6 jar (downloaded from the picocli GitHub release, outside the repo) and run through a small harness with the same cases as `StartupCommandTest`: help, `-h`, `/h`, `--server-port=8990` (picocli suggests `--server.port`), a stray `8990`, `abc`, `70000`, a missing value, valid options, port 0 and no options. The output matched every assertion of the test. Not checked: the Spring side (`main` handing the arguments to `SpringApplication.run`) and the JUnit/AssertJ code. The story stays `WIP` until `mvn clean test` passes.

## Decisions
- picocli's default parameter-exception handler prints the usage only when it has no suggestion to print, so `StartupCommand` installs its own: error, then "Possible solutions", then always the usage (both to the error stream, as the story says).
- Only the options given are handed to Spring (`--server.port=N`, `--uzzo.tools.dir=P`). The tools directory has no default in the command, so a value in `config/application.properties` is not overridden by a command-line default. The defaults in the help text are descriptive.
- `/h` is declared as a name of the help option. picocli accepts `--server.port 9000` (space) as well as `=`; the command rebuilds the argument in the `=` form for Spring.
- The execution exception handler rethrows: a failure to start (for example the port in use) is reported by Spring Boot itself, as before. `main` exits only for a non-zero status; a running server keeps the JVM alive.
- The launcher script is unchanged: it forwards its arguments, so `bin/uzzo-mcp --help` works.

## What to check on the first run
1. `mvn clean test`: the 10 cases of `StartupCommandTest` (the parameterized test needs `junit-jupiter-params`, part of `spring-boot-starter-test`).
2. `ServerPortSelectionTest` is not affected: it starts the application directly.
3. By hand: `bin/uzzo-mcp --help`, `bin/uzzo-mcp --server-port=8990` (status 2, check with `echo $?`) and `bin/uzzo-mcp --server.port=8990`.
