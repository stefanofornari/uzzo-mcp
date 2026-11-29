# Notes — discovery/US-000014

## Verification status
Not run (no Maven Central here, and the sandbox has no multicast). The JmDNS listener API was read from its source on GitHub. Tests: `ServerDiscoveryTest`, `DiscoveredServerTest` (skipped without multicast, except the latter).

## Decisions
- The default timeout is 3 seconds; a call always takes the full timeout.
- The host reported is the first IPv4 address of the answer, else the first address, else the announced host name. IPv6 hosts are put in brackets in `DiscoveredServer.endpoint()`.
- A missing `path` TXT record means `/mcp`.
