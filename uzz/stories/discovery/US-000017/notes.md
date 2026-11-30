# Notes — discovery/US-000017

## Verification status
Not run (no Maven Central here). From the LangChain4j 1.10.0 source: the default execution error handler gives the model the message of the exception, or of its cause when it has one. So `ServerUnavailableException` has no cause on purpose. Tests: `ServerToolProviderTest`, with a fake `ChatModel` that requests one tool call and repeats the result (no real LLM).

## Decisions
- `ServerToolProvider` implements `ToolProvider` and `AutoCloseable`, delegating to LangChain4j's `McpToolProvider`; a wrapper on each tool executor turns a transport failure (`ToolExecutionException`) into the error naming the endpoint. Tool errors returned by the server are results, not exceptions, so they pass through untouched.
- If the tool list cannot be fetched at all (server gone before the tools are listed), `provideTools` throws `ServerUnavailableException` naming the endpoint: without tools there is no tool call to report it on.
- `McpToolProvider` itself is not returned, because it cannot be closed; the wrapper owns the client.
