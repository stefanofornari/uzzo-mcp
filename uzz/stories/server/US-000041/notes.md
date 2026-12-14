# Notes

- `uzzo-llm` is excluded from the Spring Boot repackage: `provided` dependencies are included by default, so
  the tools were loaded by the server's class loader and ran unsandboxed.
- `ToolJarLoader` refuses a tool class that the server's class loader can load, whatever put it there.

### Keywords
- sandbox
- packaging
- uzzo-llm
