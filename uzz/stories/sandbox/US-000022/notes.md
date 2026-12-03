# Notes — sandbox/US-000022

- `CallContext` (session id, agent id, call id) lives in `server.sandbox`; an `InheritableThreadLocal` holds it. `begin` returns an `AutoCloseable`; `close` marks it ended and restores the previous one (nested calls).
- `JarToolCallback.call(String, ToolContext)` begins the context. The session id is read from the exchange Spring AI MCP puts in the tool context (`McpToolUtils.getMcpExchange(...)`, `McpSyncServerExchange.sessionId()`). Without an exchange (direct call) the session id is null.
- Agent id is always null until `tools/US-000026` registers agents.
- Grants are not read yet: nothing in the sandbox consults the context until `sandbox/US-000023`. The context is only made available (`CallContext.current()`), so "no context, no grants" holds trivially (nothing is granted).
- A thread that outlives its call keeps a context with `isActive() == false`.
- Not verified here (Maven blocked): the context rules were checked on a plain JDK; the Spring AI wiring (`getMcpExchange`, `sessionId()`) and the end-to-end test in `ServerUnderSandboxTest` need `mvn test`.

- **Threading decision (see main scope, "Tool threading model"):** server threads are pooled and reused, which is safe because the context is cleared at the end of each call. Pool threads created by a tool are kept apart by a `ToolClassLoader` per session (`tools/US-000029`), not by rules on thread reuse. Thread creation by tools stays denied in v1 (`modifyThread`).
- The context is only a pointer (session id, agent id, call id); session state lives in the session registry (main scope, "Session management and life cycle").
