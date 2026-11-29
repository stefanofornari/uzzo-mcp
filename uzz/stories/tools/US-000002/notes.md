# Notes — tools/US-000002

## Verification status
Written without compiling against the real libraries or running the tests (Maven Central is unreachable from the sandbox). Checked: the main code compiles and runs against minimal stand-in types for LangChain4j, Spring AI and SLF4J, exercising the loader (valid jar, broken jar, tool with parameters, missing directory). The story stays `WIP` until `mvn clean test` passes on JDK 21.

## Decisions
- Each jar gets its own `URLClassLoader` with the server's class loader as parent, so the `@Tool` annotation resolves from the server and the code source of the tool class is the tool jar (asserted by a test). The loaders are never closed, because the tool classes keep using them.
- Tools are exposed as Spring AI `ToolCallback`s, returned by a `ToolCallbackProvider` bean, which the MCP server starter registers.
- Only parameterless tools for now; a tool with parameters is skipped with a warning. The input schema is the empty object schema. Parameters need a schema generator and the annotation contract, both deferred.
- The tool name is `@Tool(name)`, or the method name when blank; the description is the `value` lines joined, or the name when empty. A name already registered is skipped with a warning.
- The directory comes from `uzzo.tools.dir` (default `tools`); a missing directory is logged at INFO and gives no tools.
- Tests build tool jars at test time by compiling a source string (`TestToolJars`), so the tool classes are never on the test classpath. `langchain4j-core` is pinned to 1.0.0 (`langchain4j.version`) and can be bumped.

## What to check on the first run
1. `ToolCallbackProvider`, `ToolCallback` and `ToolDefinition` are in the packages used (`org.springframework.ai.tool`, `...tool.definition`) in Spring AI 2.1, and the MCP server starter picks up a `ToolCallbackProvider` bean.
2. `tools/list` shows `Echo` with its description and `tools/call` returns the text (`ToolsOverMcpTest`).
3. The existing `list_tools_is_empty_when_no_tool_is_registered` still passes (no `./tools` directory in the project root).
