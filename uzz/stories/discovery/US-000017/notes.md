# Notes — discovery/US-000017

## Verification status
Verified by the user: the whole suite passes (the multicast tests ran on a machine with multicast).

## Decisions
- `ServerToolProvider` implements `ToolProvider` and `AutoCloseable`, delegating to LangChain4j's `McpToolProvider`; a wrapper on each tool executor turns a transport failure (`ToolExecutionException`) into the error naming the endpoint. Tool errors returned by the server are results, not exceptions, so they pass through untouched.
- If the tool list cannot be fetched at all (server gone before the tools are listed), `provideTools` throws `ServerUnavailableException` naming the endpoint: without tools there is no tool call to report it on.
- `McpToolProvider` itself is not returned, because it cannot be closed; the wrapper owns the client.
