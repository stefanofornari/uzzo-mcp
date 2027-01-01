# UzzoMCP client library

`client/uzzo-mcp-client-${project.version}.jar` holds the classes of `ste.uzzo.mcp.client`
and nothing else: no server class and no Spring class. Add it to your application's
classpath together with its dependencies, which the jar does not carry:

| Dependency | Used for |
|------------|----------|
| `org.jmdns:jmdns:${jmdns.version}` | finding servers on the local network (mDNS/DNS-SD) |
| `dev.langchain4j:langchain4j-mcp:${langchain4j-mcp.version}` | the MCP client and the tools for LangChain4j (it brings `langchain4j`) |

Finding servers:

```java
List<DiscoveredServer> servers = ServerDiscovery.discover();                    // may be empty
List<DiscoveredServer> atLeastOne = ServerDiscovery.discoverAtLeastOne(Duration.ofSeconds(2)); // throws ServerNotFoundException
```

An MCP client, for a discovered server or for a URL (closing it is up to you):

```java
McpClient first  = McpClients.connectToDiscovered();                          // the first server found
McpClient chosen = McpClients.connect(ServerDiscovery.discover().get(1));      // another one
McpClient byUrl  = McpClients.connect("http://localhost:8990/mcp");            // no discovery
```

The tools of a server in a LangChain4j service (you keep the model, the memory and the service):

```java
try (ServerToolProvider tools = ServerToolProvider.discover()) {   // or .of(server) / .of("http://...")
    Assistant assistant = AiServices.builder(Assistant.class)
        .chatModel(model)
        .toolProvider(tools)
        .build();
}
```

There is no reconnection: when the server is gone, a tool call fails with an error naming the
endpoint, which LangChain4j hands to the model as a tool error; build a new provider (it discovers again).

Register the agent before the model runs, so that your application, not the model, decides what it
asks for; the person is asked once and a denial is a result, not an exception:

```java
RegistrationResult result = tools.registerAgent("UzzoCoder", "7a84b3ea-eddb-11f1-ae82-976b6c1f3868",
    Path.of("/home/ste/projects/viber"), List.of("fs:r:/home/ste/projects/viber", "https:r:/", "userinfo:r:/"));
result.grants().forEach(g -> System.out.println(g.grant() + " accepted=" + g.accepted() + " " + g.lifetime()));
```

Grants are written `resource:mode:target`: `fs:r:<absolute directory>`, `fs:rw:<absolute directory>`,
`http:<mode>:/` or `https:<mode>:/` (mode `r`, `w` or `rw`), `userinfo:r:/` for looking up the user
and group that own files, and `process:e:mvn` for Maven builds (the `Maven` tool; the person decides it like the
other grants, and `config/tool-grants.json` must also list `processes` for the tool). Request `userinfo:r:/` only when a tool needs it, by including it in the
`grants` list of `registerAgent(...)` or `POST /uzzo/register`. The dialog describes it as "Look up the
user and group that own files" and warns "The tool can learn the names of the users and groups that own
files. It does not give access to the files." It gives names only, so reading a file still needs an `fs`
grant, and it is not an entry of `config/tool-grants.json` (whose `jvm` resource lists
administrator-approved JVM operations such as `shutdownHooks`). Any other `userinfo` mode, target or spelling is refused with an error naming the
grant, before the person is asked.

A server that refuses the request (a malformed grant) gives a `ServerRequestException` with its message.
`tools.endSession()` ends the session at once (the server drops the grants and tool instances); the
provider is then unusable (`SessionEndedException`) and nothing reconnects. `close()` ends it too.

Discovery uses multicast, which stays within the local network segment and is often blocked
in containers, some VPNs and guest networks. There, connect with an explicit URL.
