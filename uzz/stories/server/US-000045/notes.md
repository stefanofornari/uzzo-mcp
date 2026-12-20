# Notes — server/US-000045

- A servlet filter (`RpcLogFilter`), not a Spring AI hook: the wire is the HTTP layer, and the filter sees the registration endpoint too. Ordered first, so refusals by other filters are logged.
- The response is copied by `TeeResponse` while the client gets it unchanged. An SSE stream is cut into events at every flush, so a long-running call is visible while it runs; the rest is logged when the response completes (`AsyncListener` when the call went async).
- The request body is read up front and replayed (`ReplayableRequest`); with the logger off the filter is skipped, so nothing is read or buffered.
- A failure while logging is reported on `ste.uzzo.mcp.server.RpcLogFilter`, outside the hierarchy of the wire logger, and never fails the request.
- Not verified against a running server with a real SSE client; covered by filter tests with mock requests.
