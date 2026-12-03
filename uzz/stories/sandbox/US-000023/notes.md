# Notes — sandbox/US-000023

- Session state (agent, grants, tool instances, class loaders) is kept in a server-side registry keyed by the MCP session id; see "Session management and life cycle" in the main scope.
- Open point to settle here, before the grant lifetime "session": how the server learns that a session ended (a Spring AI MCP callback, or an inactivity expiry the server controls). The server must not rely on the client sending `DELETE`.
- A thread that outlives its call keeps an ended context; per "Tool threading model" in the main scope.
