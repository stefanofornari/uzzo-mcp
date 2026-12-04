# Notes — sandbox/US-000024

- A directory grant is the resource string `fs:ro:<dir>` or `fs:rw:<dir>` (`FileGrant`); anything else gives no file access. The manager asks `GrantStore.findMatching` with the current `CallContext`, so lifetimes (call, session, duration) and session binding are those of `sandbox/US-000023`.
- The sandbox reaches the grants through `ActiveGrants`, set when the `GrantStore` bean is created: the manager is installed before Spring starts. Without it (or with no call context) nothing is granted.
- Paths are canonicalised at check time, both the requested path and the granted directory (links resolved; for a missing file the closest existing parent, and a missing part with `..` gives no match). Consequence: a symbolic link inside the directory that points outside cannot be read, written or deleted through the link.
- Actions: `read` and `readlink` need `ro` or `rw`; `write` and `delete` need `rw`; `execute` and `<<ALL FILES>>` are never allowed; every action of a permission must be covered.
- **`.class`/`.jar` reads narrowed (decided with the product owner):** allowed only under the JDK home, the class path (including the entries jars name in their manifest `Class-Path`, and `surefire.real.class.path`), the module path, the jars of the tools (`ToolClassLoader.isToolJar`), the jars of the class path found by their manifests. Everywhere else they need a grant like any other file. Risk: a class path entry the JVM adds in a way not listed here would be denied under the manager; the symptom is a tool failing with `Denied ... read ... .jar`.
- A tool is no longer allowed to read other tool jars or any jar on the machine.
- Verified with `mvn test` (whole suite passes), also on a real JDK 21 with 20 scenarios.
