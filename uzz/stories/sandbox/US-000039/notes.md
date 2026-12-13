# Notes — sandbox/US-000039

- `ToolGrants.load(file)` parses with Jackson (line and block comments on, duplicate keys refused while parsing) and then checks the structure by hand, so every problem is reported as a `ToolGrantsException` naming the file and the problem. Beyond the listed problems it also refuses a key that is not `<jar>!<class>`, a non-string or blank name, and a name listed under both `r` and `rw` (one name, one entry per resource).
- It is a Spring bean created by `ToolsConfiguration`, before the tool jars are scanned, so a bad file stops the server before any tool code runs. The file is `config/tool-grants.json` of the working directory; the property `uzzo.tools.grants-file` overrides the path (used by the startup tests, not documented for users).
- An entry is "for a tool that is not there" when no discovered tool class matches `<jar file name>!<class>` (`ToolJarLoader.toolClasses()`: classes with at least one registered `@Tool`). Such an entry only logs a warning.
- Nothing applies the grants yet: `mayRead` and `mayWrite` are what `sandbox/US-000040` will use.
