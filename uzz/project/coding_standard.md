# Coding Standard

## Purpose

This standard applies to all Java source and tests in the UzzoMCP Server (`uzzo-mcp-server`).

## General Principles

- Prefer clear, readable, and maintainable code.
- Keep components small and focused.
- Favour composition over duplication.
- Write code that is easy to test.
- Respect the sandbox: tool code must not open network connections, execute external processes, exit the JVM, read or change system properties and environment variables that the grants file does not list for it, and may touch the filesystem only inside the configured allowed roots.

## Java Conventions

- Target Java 21 LTS (`java.version` in `pom.xml`).
- Use `ste.uzzo.mcp` as the root package (the application class is `ste.uzzo.mcp.server.UzzoMcpApplication`).
- Prefer `final` classes and fields where inheritance or mutation is not required.
- Use constructor injection for Spring beans; avoid field injection.
- Keep MCP tool registrations on small, dedicated classes.
- Use lazyjava library (see library/lazyjava/getting-started.md):
  - Use annotations to validate parameters at runtime
  - Use `Safe` from `lazyjava-core` for null-safe utilities and validation when it preserves behavior and makes the code clearer. Its helpers are default instance methods: classes that use them should `implement Safe` and call the methods directly; do not use static imports.
  - Prefer `safe(value, consumer)` or `ifNotNull(value, runnable)` for simple work guarded by a null check. Use `requireNonNull`, `requireFullyNonNull`, `requireNonEmpty`, or `requireNonBlank` only when their validation and exception behavior matches the intended contract.
  - Keep explicit null checks for early returns, value/default selection, compound conditions, checked-exception handling, or other control flow that `Safe` would obscure or cannot express.

## Testing Conventions

- Use JUnit Jupiter for tests.
- Use AssertJ with BDD style assertions via then() rather than assertThat().
- Tests run with `-Djava.security.manager=allow`, as configured for Maven Surefire.
- Test names must use snake_case format.
- Prefer behavior-focused test names.
- Use snake_case naming only for test method names.

## Documentation Conventions

- Document public and non-obvious classes and methods with Javadoc.
- Keep comments focused on intent and rationale, not on restating the code.
- Update `README.md` when user-visible behaviour or requirements change.

## Static Methods and Classes
- Avoid static methods unless for specific needs (e.g. a singleton)
- If some logic makes sense to be implemented as a standalone function, prefer
  using an interface with default methods rather than static methods.

### Keywords
- coding-standard
- conventions
- style
- quality
- testing
- java-21
- spring-boot
