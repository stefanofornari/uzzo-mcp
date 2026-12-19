# Creating an Agent Session and Using MCP Tools

UzzoMCP exposes tools over Streamable HTTP at `/mcp`. A client starts an MCP session, discovers the tools available in that session, and calls them by name with JSON arguments. The server keeps the session alive across requests using the `Mcp-Session-Id` header.

## Use the client library with a LangChain4j agent

The client library provides `ServerToolProvider`, a LangChain4j `ToolProvider`. Creating one connects to the server and initializes an MCP session. LangChain4j lists the server's tools and makes them available to the model; the model can request a tool call during the agent's conversation.

Use the client library as the Maven dependency `com.github.stefanofornari:uzzo-mcp-client:<version>`. It contains only the `ste.uzzo.mcp.client` classes and declares LangChain4j MCP and JmDNS as transitive dependencies.

Add it to a Maven agent application:

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>uzzo-mcp-client</artifactId>
    <version>${uzzo-mcp.version}</version>
</dependency>
```

And use it as in the snippet below.

```java
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import ste.uzzo.mcp.client.RegistrationResult;
import ste.uzzo.mcp.client.ServerToolProvider;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;

interface Assistant {
    String chat(String message);
}

static String runAgent(ChatModel chatModel) throws Exception {
    Path project = Path.of("/work/project"); // replace with the agent's absolute project path
    try (ServerToolProvider tools = ServerToolProvider.of("http://localhost:8990/mcp")) {
        RegistrationResult registration = tools.registerAgent(
            "Project assistant",
            UUID.randomUUID().toString(),
            project,
            List.of(
                "fs:r:" + project,   // read files and list directories under the project
                "https:r:/",          // connect to any website over HTTPS
                "userinfo:r:/"));     // look up the user and group that own files

        if (registration.grants().stream().anyMatch(grant -> !grant.accepted())) {
            throw new IllegalStateException("The requested access was not approved");
        }

        Assistant assistant = AiServices.builder(Assistant.class)
            .chatModel(chatModel)
            .toolProvider(tools)
            .build();

        return assistant.chat("Use the available MCP tool to help with this task.");
    }
}
```

`registerAgent` is optional for tools that need no protected resources. It registers the agent in this provider's session before the model runs. The person using the server is asked to approve or deny each requested grant; check `RegistrationResult` rather than assuming a request was approved. Each grant is written `resource:mode:target`:

| Grant | What it is for |
|-------|----------------|
| `fs:r:<directory>` | Read-only access to a directory: tools can read files and list directories anywhere under it, but cannot create, change or delete anything. Use `fs:rw:<directory>` when tools must write too. The directory must be an absolute path. |
| `https:r:/` (or `http:r:/`) | Connections to URLs over HTTPS (or plain HTTP) to any host: tools can call web services. The target is always `/` for now, so it is not limited to one site; request it only when the task needs the internet. |
| `userinfo:r:/` | Looking up the user and group that own files, for example what a Git tool does when it opens a repository. It gives names only and no access to the files, which still need an `fs` grant. |

The base directory is a starting location for tools, not a filesystem grant by itself.

Request only the access the task needs. For example, `https:r:/` permits HTTPS connections to any host in the current sandbox, so it should only be requested when necessary and with the user's approval. Without an applicable grant, a tool that attempts a protected operation receives a tool error.

Request `userinfo:r:/` only when a tool needs to look up the user and group that own files. Include it in the same `grants` list as the other grants (for example in `registerAgent(...)` or in a `POST /uzzo/register` request). The dialog describes it as "Look up the user and group that own files" and warns "The tool can learn the names of the users and groups that own files. It does not give access to the files." It gives names only, so reading a file still needs an `fs` grant. Any other mode, target or spelling of a `userinfo` grant is refused with an error that names the grant, before the person is asked. It is not an entry of `config/tool-grants.json`; that file's `jvm` resource lists only `shutdownHooks`.

A provider belongs to one MCP session; close it when the agent is finished. Closing ends the session on the server, drops its grants and session tool instances, and closes the client. A provider does not reconnect if the server stops or restarts.

## Discovering a server

The client library uses mDNS/DNS-SD to browse for the `_mcp._tcp.local.` service on the local network. Discovery returns server names, endpoints, and advertised metadata; it does not connect or create an MCP session. The default discovery timeout is three seconds, and `ServerDiscovery.discover(timeout)` waits for the full timeout so it can collect all servers.

When the agent should let the user choose a server, discover the candidates first and connect to the selected one:

```java
import java.time.Duration;
import java.util.List;

import ste.uzzo.mcp.client.DiscoveredServer;
import ste.uzzo.mcp.client.ServerDiscovery;
import ste.uzzo.mcp.client.ServerToolProvider;

List<DiscoveredServer> servers = ServerDiscovery.discover(Duration.ofSeconds(3));
servers.forEach(server ->
    System.out.println(server.name() + " - " + server.endpoint()));

DiscoveredServer selected = servers.stream()
    .filter(server -> server.name().equals("My UzzoMCP server"))
    .findFirst()
    .orElseThrow();

try (ServerToolProvider tools = ServerToolProvider.of(selected)) {
    // Use this server's tools with the agent as shown above.
}
```

For a simpler flow, `ServerToolProvider.discover()` performs discovery with the default timeout and connects to the first result. Use `ServerToolProvider.discover(timeout)` to change the timeout. If discovery returns no servers, or the network blocks multicast (for example on some VPNs, containers, or guest Wi-Fi), connect with an explicit URL using `ServerToolProvider.of(url)`.

## MCP session and tool-call sequence

A custom MCP client can perform the same lifecycle directly:

1. POST an `initialize` JSON-RPC request to `http://localhost:8990/mcp`. Read the `Mcp-Session-Id` response header.
2. Send `notifications/initialized` with that session header.
3. Send `tools/list` with the same header. Use the returned tool names, descriptions, and `inputSchema` to decide which tool can handle the task and what arguments it requires.
4. Send `tools/call` with the same header, the selected tool name, and arguments conforming to its schema.
5. When finished, send HTTP `DELETE` to `/mcp` with the session header.

For example, the JSON-RPC body of a call is:

```json
{
  "jsonrpc": "2.0",
  "id": 3,
  "method": "tools/call",
  "params": {
    "name": "ToolName",
    "arguments": {
      "text": "hello"
    }
  }
}
```

For a tool with no arguments, use `"arguments": {}`. The result is a normal MCP tool result; failures, including sandbox denials and invalid arguments, are returned as tool errors. Continue to send the same `Mcp-Session-Id` on every request after initialization—starting a new session for each request loses the session's registration and grants.

An application that needs to register an agent with a custom MCP client can POST JSON to `/uzzo/register` on the same server, including the active `Mcp-Session-Id` header. The body has `name`, `id` (a UUID), `basedir`, and `grants` fields. The server asks the person to decide on the requested grants and returns the outcome for each one. The client library's `ServerToolProvider.registerAgent(...)` performs this registration for its own session.

## Try the curl examples

The repository's `scripts/` directory demonstrates the same protocol:

```sh
scripts/initialize.sh
scripts/list-tools.sh
scripts/call-tool.sh <tool-name> [arguments-as-JSON]
```

Set `UZZO_MCP_URL` to use a different endpoint; it defaults to `http://localhost:8990/mcp`. These scripts keep the session ID in a temporary file between invocations. As with any client, the server may deny a call when the session does not have the grant the tool needs.
