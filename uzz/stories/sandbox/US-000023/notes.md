# Notes — sandbox/US-000023

- Session state (agent, grants, tool instances, class loaders) is kept in a server-side registry keyed by the MCP session id; see "Session management and life cycle" in the main scope.
- Settled: see the decision below.
- A thread that outlives its call keeps an ended context; per "Tool threading model" in the main scope.
- Decided with the product owner: own registry with a servlet filter for `DELETE` and our own inactivity expiry (default 30 minutes, `uzzo.sessions.idle-timeout`); no reliance on Spring AI. Spring AI 2.1.0 has no session-closed callback and no idle-timeout property (`session-idle-timeout` is only proposed for 2.1.1, spring-ai PR 7193); the MCP SDK evicts idle sessions on its own sweep (30 minutes by default) and does not tell us.
- Client side of the same flow: `discovery/US-000032` (`endSession()`).
