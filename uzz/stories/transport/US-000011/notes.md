# Notes — transport/US-000011

## Verification status
Verified by the user: the server is seen advertising on the network; the earlier failure of the two-servers test led to the per-server host label below.

## Decisions
- JmDNS version `3.6.2` is the newest tag found on GitHub; bump it in `pom.xml` (`jmdns.version`) if a newer one is on Maven Central.
- `ServiceAdvertiser` listens to `ApplicationReadyEvent` (the server is listening) and is a `DisposableBean` (goodbye at shutdown). The port is `local.server.port`, so random and explicit ports are handled alike.
- The instance name is `uzzo-mcp-server`; JmDNS renames a clashing name itself (two servers on one machine get different names).
- Each server gives JmDNS its own host label, `uzzo-mcp-<port>` (so SRV points to `uzzo-mcp-<port>.local.`). With the machine name shared by every JmDNS instance, two servers on one machine (or in one test JVM) clashed on the host name and one was not found: the first run of `two_servers_are_announced_with_different_names_and_ports` failed that way. The host label is not used by clients, which resolve it from the same answer.
- Registering blocks for about a second while JmDNS probes the name, so the "listening on port" log precedes the "Advertised" log by that time.
- Tests that start the whole server run on a real network and filter the answers by port, because other test contexts of the same JVM advertise too.
- The mDNS bind address uses Spring Boot's standard `server.address` property (e.g. `--server.address=192.168.1.144`). When unset, JmDNS auto-detects the interface; set it to force advertisement on a specific network interface.
