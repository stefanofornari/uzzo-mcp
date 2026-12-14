# Notes

- `uzzo-llm` is not a dependency of the server: `maven-dependency-plugin` copies its shaded jar into the
  distribution. As a `provided` dependency, Spring Boot's repackage put the tools (loaded by the server's class
  loader, so unsandboxed) and their libraries in the server jar.
- `ToolJarLoader` refuses a tool class that the server's class loader can load, whatever put it there.

### Keywords
- sandbox
- packaging
- uzzo-llm
