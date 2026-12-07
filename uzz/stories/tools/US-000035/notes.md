# Notes — tools/US-000035

- The MCP schema is built from the `@Tool` method's supported Java parameter types. `@P` may override a parameter name, add its description, or mark it optional; annotations with default values are skipped as unsupported.
- Parameter names use compiled Java parameter metadata when present; otherwise the tool developer must provide `@P(name = ...)`.
- Arguments are parsed and type-checked before invocation. Unknown fields, missing required values, malformed JSON, and mismatched types return a safe tool error without invoking the method.
- An omitted optional reference parameter is passed as `null`; an omitted optional primitive uses its Java zero value.
