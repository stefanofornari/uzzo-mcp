# Notes

- Technical check: the LangChain4j API doc lists `StreamableHttpMcpTransport.getMcpSessionId()`, so `McpClients.open` keeps the transport next to the client and the library reads the id from it. The doc says it applies to the legacy protocol; the tests against a real server (`AgentSessionTest`) are what confirm it for the modern one. If the id turns out to be null there, the request fails with "The MCP session has no id".
- `registerAgent(name, id, basedir, grants)` is on `ServerToolProvider` (the provider owns the client and its session). It is a plain `POST <origin>/uzzo/register` with `java.net.http`, with a 5 minute timeout because the person may take their time on the dialog.
- No JSON library in the client jar: `Json` quotes and parses just what the two requests need.
- Errors: server answer outside 2xx → `ServerRequestException` with the `error` of the server; unreachable → `ServerUnavailableException`; denial is a normal `RegistrationResult`.
