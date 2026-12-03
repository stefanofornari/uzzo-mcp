# Notes — tools/US-000029

- **Isolation is by class loader (decision, main scope "Tool threading model"):** each session gets its own `ToolClassLoader` for each tool jar, created at the session's first use of tools and closed when the session ends or registers again. A tool class is therefore loaded once per session, so its statics, pools and threads never cross sessions. This is stronger than a per-session instance alone, which would still share static state.
- At startup the jars are scanned once to find `@Tool` methods, with a discovery class loader: classes are loaded without being initialised and no instance is created; the loader is dropped afterwards (`tools/US-000002` keeps the loaders of that scan only as long as needed).
- The sandbox rule does not change: tool code is any class defined by a `ToolClassLoader`.
