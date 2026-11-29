# Notes — sandbox/US-000006

## Verification status
The JUnit tests could not be run here (no Maven Central). The rules were run on the real JDK 21 with a tool jar built apart (loaded by `ToolClassLoader`, the manager installed) and the real `GetPublicAddress` class: a socket connection, a listener, name resolution, `java.net.http.HttpClient`, `URL.openStream`, a thread started by the tool and a lambda in the tool were all denied with `SecurityException`; a harmless tool returned its value; the local address service received 0 requests. Not checked: the JUnit/AssertJ code and the Spring server. The story stays `WIP` until `mvn clean test` passes and the roundtrip shows `GetPublicAddress` denied.

## Decisions
- Denied permissions for tool code: every `SocketPermission` (connect, resolve, listen, accept), every `URLPermission` and `NetPermission("accessUnixDomainSocket")`. `java.net.http.HttpClient` checks `URLPermission` in the calling thread and then connects from its own thread, where no tool class is on the stack, so the URL permission is what stops it.
- Name resolution is denied too, which is why a connection to `localhost` already fails at the resolve step.
- The `SecurityException` reaches the tool; `JarToolCallback` rethrows it as an `IllegalStateException` whose cause it is. How the client sees it is `transport/US-000007`; logging of the denial is `sandbox/US-000008`.
- Out of this story: external process execution, JVM exit, system properties and filesystem confinement.

## What to check on the first run
1. `mvn clean test`: `SandboxSecurityManagerTest` (tool code cases).
2. `bin/uzzo-mcp --server.port=8990` then `scripts/roundtrip.sh`: `GetPublicAddress` must no longer return your address. Until `transport/US-000007` the client may see a generic error instead of a clean tool error.
