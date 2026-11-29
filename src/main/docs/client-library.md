# UzzoMCP client library

`client/uzzo-mcp-client-${project.version}.jar` holds the classes of `com.uzzomcp.client`
and nothing else: no server class and no Spring class. Add it to your application's
classpath together with its dependencies, which the jar does not carry:

| Dependency | Used for |
|------------|----------|
| `org.jmdns:jmdns:${jmdns.version}` | finding servers on the local network (mDNS/DNS-SD) |

Finding servers:

```java
List<DiscoveredServer> servers = ServerDiscovery.discover();                    // may be empty
List<DiscoveredServer> atLeastOne = ServerDiscovery.discoverAtLeastOne(Duration.ofSeconds(2)); // throws ServerNotFoundException
```

Discovery uses multicast, which stays within the local network segment and is often blocked
in containers, some VPNs and guest networks. There, connect with an explicit URL.
