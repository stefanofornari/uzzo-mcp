# Notes — discovery/US-000014

## Verification status
Not run (no Maven Central here, and the sandbox has no multicast). The JmDNS listener API was read from its source on GitHub. Tests: `ServerDiscoveryTest`, `DiscoveredServerTest` (skipped without multicast, except the latter).

## Decisions
- Resolution follows what JmDNS's own `list()` collector does: a service added with data is taken at once, otherwise it is requested with `requestServiceInfo(type, name, true)` (persistent) so that the answer reaches `serviceResolved`; services still unresolved when the timeout ends get one 1-second `getServiceInfo`. The first version asked non-persistently and found nothing.
- A service that was registered a moment ago is not answered to a client that starts later until JmDNS has finished announcing it (about 4 seconds; with an advertiser that had been up for 6 seconds the answer came in 0.3 s). So a client started within a few seconds of a server may miss it with the default timeout; the tests wait for the advertisement to settle (`MulticastNetwork.awaitAdvertised`). Found by reproducing the failure in the sandbox with JmDNS built from source.
- The timeout is the listening window; the call returns about 2 seconds later because closing JmDNS takes that long (measured: a 3 s timeout returned after 5 s).
- The default timeout is 3 seconds; a call always takes the full timeout.
- The host reported is the first IPv4 address of the answer, else the first address, else the announced host name. IPv6 hosts are put in brackets in `DiscoveredServer.endpoint()`.
- A missing `path` TXT record means `/mcp`.
