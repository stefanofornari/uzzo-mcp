# Development Framework

## Purpose

How the UzzoMCP Server is built, tested, and run.

## Technology Stack

- **Language / Runtime**: Java 21 LTS (run with `-Djava.security.manager=allow`)
- **Frameworks / Libraries**: Spring Boot `4.2.0`, Spring AI `2.1.0` (`spring-ai-starter-mcp-server-webmvc`, Streamable HTTP transport)
- **Command line**: picocli (parsing, help and errors of the startup options)
- **Build Tool**: Maven (`spring-boot-maven-plugin`, packaging `jar`)
- **Test Tools**: JUnit Jupiter and AssertJ (via `spring-boot-starter-test`), Maven Surefire with `-Djava.security.manager=allow`

## Development Workflow

- Follow TDD where practical: write a failing test, make it pass, then refactor.
- Keep the server buildable and startable after every change.
- Verify changes with `mvn clean package` before handing them over.

## Build and Execution

- **Build**: `mvn clean package`
- **Test**: `mvn test`
- **Run**: `java -Djava.security.manager=allow -jar target/uzzo-mcp-server-*.jar`

### Keywords
- development-framework
- toolchain
- build
- testing
- workflow
- spring-boot
- spring-ai
- mcp
