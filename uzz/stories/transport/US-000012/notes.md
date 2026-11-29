# Notes — transport/US-000012

## Verification status
Tests written; the user ran the suite and accepted the result.

## Decisions
- `JmDnsFactory` is a bean; the test replaces it with a factory that throws, so the real startup path (`ServiceAdvertiser` as an `ApplicationListener`) is exercised. The test sets `spring.main.allow-bean-definition-overriding=true` for that.
- `ServiceAdvertiser.advertise` catches every exception, logs a one-line WARN (`The server is not advertised on the local network: <exception>`), keeps the stack trace for DEBUG, and closes whatever was opened.
