# Notes — transport/US-000012

## Verification status
Not run (no Maven Central here). Tests to run: `AdvertisementFailureTest`, which needs no multicast.

## Decisions
- `JmDnsFactory` is a bean; the test replaces it with a factory that throws, so the real startup path (`ServiceAdvertiser` as an `ApplicationListener`) is exercised. The test sets `spring.main.allow-bean-definition-overriding=true` for that.
- `ServiceAdvertiser.advertise` catches every exception, logs a one-line WARN (`The server is not advertised on the local network: <exception>`), keeps the stack trace for DEBUG, and closes whatever was opened.
