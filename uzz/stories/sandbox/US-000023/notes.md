# Notes — sandbox/US-000023

- Session state (agent, grants, tool instances, class loaders) is kept in a server-side registry keyed by the MCP session id; see "Session management and life cycle" in the main scope.
- Settled: see the decision below.
- A thread that outlives its call keeps an ended context; per "Tool threading model" in the main scope.
- Decided with the product owner: own registry with a servlet filter for `DELETE` and our own inactivity expiry (default 30 minutes, `uzzo.sessions.idle-timeout`); no reliance on Spring AI. Spring AI 2.1.0 has no session-closed callback and no idle-timeout property (`session-idle-timeout` is only proposed for 2.1.1, spring-ai PR 7193); the MCP SDK evicts idle sessions on its own sweep (30 minutes by default) and does not tell us.
- Client side of the same flow: `discovery/US-000032` (`endSession()`).
- Implemented in `server.sandbox`: `SessionRegistry` (touch / isActive / end / sweep, end listeners), `GrantStore` (add, find), `Grant`, `Lifetime`, `SessionEndFilter` (HTTP DELETE on the MCP endpoint) and `SessionConfiguration` (beans; `uzzo.sessions.idle-timeout`, default 30m). `JarToolCallback` touches the session at every call.
- No thread: expiry is checked when the registry or the store is used (`touch`, `isActive`, `find`), so an idle session is ended when something next touches the registry. Its grants are never found after the timeout, whatever happens first. Nothing is held for it beyond the grant list until then.
- A resource is a plain string for now (`fs:ro:/path`); US-000024 and US-000025 give it a meaning and make the SecurityManager call `GrantStore.find` with the current `CallContext`. Until then nothing in the sandbox reads the grants, so the behaviour of tools is unchanged.
- A CALL grant is bound to the first call that finds it (`Grant.boundCall`) and ends when that call's context is closed. A grant never used stays until its session ends.
- An id the registry does not know has no grants; a session that expired and is used again with the same id starts with none.
- Not verified here (Maven blocked): the unit tests of registry and store ran on a plain JDK against the real classes with stubbed assertions (20 pass); `SessionEndFilterTest` and the end-to-end DELETE test in `ServerUnderSandboxTest` need `mvn test`.
