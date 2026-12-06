# Notes

- Technical check: the LangChain4j API doc does not say whether `close()` of the transport sends the DELETE, so the library sends it itself (`ServerSession.end`) with the id of `getMcpSessionId()`; it then closes the client quietly. A second DELETE from the client's own close is harmless (the server answers 404 or ignores it).
- 404 on the DELETE counts as ended (the server no longer knows the session); any other non-2xx is a `ServerRequestException`; unreachable → `ServerUnavailableException` and the session stays "not ended".
- After the end, `provideTools`, the tool executors and `registerAgent` throw `SessionEndedException` before touching the network, so nothing reconnects.
- `close()` of the provider ends the session first (best effort: a gone server does not stop the close).
