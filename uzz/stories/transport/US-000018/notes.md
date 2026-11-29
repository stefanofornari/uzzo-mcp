# Notes — transport/US-000018

## Verification status
The assembly could not be built here (Maven Central is unreachable from the sandbox). Checked so far: the pom and the assembly descriptor are well-formed XML, the scripts pass `bash -n`, and the launcher was run against a stand-in jar (from another directory, through a symlink, with `JAVA_HOME`, with arguments, with the jar missing). The story stays `WIP` until `mvn clean package` produces the package and the server starts from it.

## Decisions
- Modelled on the uzz-api project, simplified: one self-contained launcher instead of `scriptutils`, `bashopts.sh`, `launch` and `upgrade`, and `java -jar` on the repackaged Spring Boot jar instead of `PropertiesLauncher` with a classpath built from `lib/` (tool jars are loaded later from `tools/` and must stay off the server classpath).
- Launcher scripts are not filtered by the assembly (shell `${...}` would clash with Maven filtering); only `docs/version` is.
- The package root is the working directory, so `./config/application.properties`, `./tools` and `./log` resolve there.
- JVM options of an installation go in `config/uzzo-mcp.conf` (uzz-api used `conf/<script>.conf`), to keep a single configuration directory.
- `maven-assembly-plugin` is declared after `spring-boot-maven-plugin` so that `repackage` runs first and the executable jar is the one copied to `lib/`.
- The `dir` output is `target/uzzo-mcp-server-<version>/` and the archive `target/uzzo-mcp-server-<version>.tar.gz` (`appendAssemblyId=false`, no base directory inside the archive).
- `tools/US-000009` extends this package with `tools/demo-tools.jar`.

## What to check on the first run
1. `mvn clean package` succeeds and `target/uzzo-mcp-server-0.0.0-SNAPSHOT/` has `bin`, `lib`, `config`, `tools`, `log`, `docs`.
2. `bin/uzzo-mcp` starts the server and logs `MCP server listening on port N`; `log/uzzo-mcp.log` is created.
3. `docs/version` shows the project name and version (filtering worked).
