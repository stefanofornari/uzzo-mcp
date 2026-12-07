# Notes — tools/US-000029

- **Isolation is by class loader (decision, main scope "Tool threading model"):** each session gets its own `ToolClassLoader` for each tool jar, created at the session's first use of tools and closed when the session ends or registers again. A tool class is therefore loaded once per session, so its statics, pools and threads never cross sessions. This is stronger than a per-session instance alone, which would still share static state.
- At startup the jars are scanned once to find `@Tool` methods, with a discovery class loader: classes are loaded without being initialised and no instance is created; the loader is dropped afterwards (`tools/US-000002` keeps the loaders of that scan only as long as needed).
- The sandbox rule does not change: tool code is any class defined by a `ToolClassLoader`.

## Implementation

1. At startup `ToolJarLoader` scans each jar with a loader that is closed afterwards: classes are loaded, not initialised, no instance is made. It keeps a `ToolSpec` (jar, class, method, name) and checks that the class has a constructor the server can call (`ToolConstructors`: none, `DotEnv`, `Path`, or both in either order; the one with most parameters wins).
2. `SessionTools` holds, for each session, a `ToolClassLoader` per jar and the instances. `JarToolCallback` asks it for the instance inside the call context, so the constructor runs as part of the session. The base directory comes from `AgentRegistration.agent(sessionId)`; `null` when the session has not registered.
3. The state of a session is discarded (loaders closed) when the session ends (`SessionRegistry.onEnd`) and at every registration (`AgentRegistration.onRegistered`), also when the person denies everything. A call in flight while its session is discarded may fail with a class loading error: accepted.
4. Calls with no MCP session (a tool called directly, as the tests do) share one state under an empty key that is never discarded.
5. The agent id of the `CallContext` is filled from the registration (`sandbox/US-000034`).
6. Each session's DotEnv overlays the shared tool configuration with the server-managed `uzzo.dirs.project` value for that session. The property is empty without a registration, and exposing a path does not grant filesystem access.
