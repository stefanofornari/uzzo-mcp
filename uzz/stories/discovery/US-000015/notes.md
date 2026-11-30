# Notes — discovery/US-000015

## Verification status
Verified by the user: the whole suite passes (the multicast tests ran on a machine with multicast).

## Decisions
- `ServerDiscovery.discover` returns an empty list when nothing answers; `discoverAtLeastOne` throws `ServerNotFoundException` (a `DiscoveryException`). Both exceptions are unchecked.
- The message states the service type, the timeout in ms and the explicit-URL hint.
- Resources are released by closing the JmDNS instance in a try-with-resources; the test compares the JmDNS threads before and after a failed call.
