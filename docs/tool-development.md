# Developing and Installing a Tool

UzzoMCP loads server-side tools from Java JARs in its tools directory. Each tool is a class with at least one method annotated with LangChain4j's `@Tool`. The server scans the directory at startup, registers the discovered tool names and schemas with MCP, and creates a tool instance for a session when that session first calls it.

## Write a tool

This minimal tool returns a greeting and has one required string argument:

```java
package example.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

public final class GreetingTool {
    public GreetingTool() {
    }

    @Tool(name = "Greet", value = "Greet a person by name")
    public String greet(@P(name = "name", value = "The name to greet") String name) {
        return "Hello, " + name + "!";
    }
}
```

The `@Tool` name and description are shown to MCP clients. If the name is omitted, the Java method name is used. Parameters become the tool's input schema; the example's `@P(name = ...)` gives the argument a stable client-facing name without relying on compiler parameter metadata.

Supported parameter types are `String`, `char`, booleans, integral and floating-point primitives and wrappers, `BigInteger`, and `BigDecimal`. Use `@P` to add a description or mark a parameter optional. Otherwise, parameter names must be preserved by compiling with `-parameters`. `@P.defaultValue` is not supported. Invalid or missing arguments are returned to the MCP client as tool errors.

## Build the JAR

Build the class with Java 21 and package its `.class` files into a JAR. Add `dev.langchain4j:langchain4j-core` as a compile-time dependency to use `@Tool` and `@P`, using a version compatible with the UzzoMCP server release. The server provides those annotations at runtime, so do not bundle the server or Spring classes in the tool JAR.

A plain JAR is sufficient when the tool uses only the JDK and server-provided APIs. The tool class loader loads your JAR and delegates to the server's class loader; it does not search neighboring dependency JARs. Package any other libraries your tool needs into its JAR, while avoiding server/framework classes that are already provided by the server.

For example, this Maven POM builds a JAR for a tool using the `@Tool` API. The optional `lazyjava-core` dependency is needed only if the tool uses the server-provided `DotEnv` constructor:

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <groupId>example.tools</groupId>
    <artifactId>uzzo-greeting-tool</artifactId>
    <version>1.0.0</version>

    <properties>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <langchain4j.version>1.24.1</langchain4j.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>dev.langchain4j</groupId>
            <artifactId>langchain4j-core</artifactId>
            <version>${langchain4j.version}</version>
            <scope>provided</scope>
        </dependency>
        <!-- Include only when the tool uses DotEnv. -->
        <dependency>
            <groupId>com.github.stefanofornari</groupId>
            <artifactId>lazyjava-core</artifactId>
            <version>0.0.3</version>
            <scope>provided</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.13.0</version>
                <configuration>
                    <release>21</release>
                    <parameters>true</parameters>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
```

Use the LangChain4j version compatible with the server you deploy against. Build with `mvn package`; with this example POM, the output is `target/uzzo-greeting-tool-1.0.0.jar`. If the tool uses third-party libraries not already available from the server, package those dependencies into the tool JAR (for example, with Maven Shade).

## Install and verify

1. Copy the JAR directly into the server's `tools/` directory. In a distribution, this is the `tools/` directory beside `bin/` and `lib/`. By default, the server resolves `tools/` relative to its working directory. To use another directory, set the `uzzo.tools.dir` configuration property.
2. Restart the server. JARs are scanned only at startup; adding a JAR to a running server does not load it.
3. Check the server log for a `Registered tool` message, then list the tools from an MCP client. The repository's `scripts/list-tools.sh` can list them after opening a session with `scripts/initialize.sh`.
4. Call the tool using its registered name and arguments matching its input schema. For the example above, the call arguments are `{"name":"Ada"}`.

The loader scans JARs directly inside the configured directory, not nested directories. A non-JAR file is ignored. An unreadable JAR or invalid tool class is skipped with a warning; duplicate tool names are skipped rather than replacing an already registered tool.

## Call the sample with curl

With the server running and the JAR containing `GreetingTool` in `tools/`, open an MCP session:

```sh
scripts/initialize.sh
```

Then call `Greet` with the `name` argument from its input schema. The command below uses the session ID saved by the initialization script:

```sh
UZZO_MCP_URL="${UZZO_MCP_URL:-http://localhost:8990/mcp}"
SESSION_FILE="${UZZO_MCP_SESSION_FILE:-${TMPDIR:-/tmp}/uzzo-mcp-session}"
SESSION_ID=$(cat "$SESSION_FILE")

curl -sS "$UZZO_MCP_URL" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -H "Mcp-Session-Id: $SESSION_ID" \
  -d '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"Greet","arguments":{"name":"Ada"}}}'
```

The tool returns `Hello, Ada!`. The repository helper does the same call and formats the result when `jq` is installed:

```sh
scripts/call-tool.sh Greet '{"name":"Ada"}'
```

## Constructors and session context

The server can create tool classes using a no-argument constructor, a constructor that takes `DotEnv`, one that takes `Path`, or a constructor with both `DotEnv` and `Path` in either order. The `Path` is the base directory registered for that agent; it is `null` if the agent has not registered. It is only a starting path and does not grant filesystem access.

`DotEnv` provides the server-managed tool configuration and session-specific directories:

- Read a configured tool setting as `env.get("api_key")`; the server looks it up under `uzzo.tools.api_key`.
- Read the registered project directory with `env.get("uzzo.dirs.project")`. It is empty until the agent registers a base directory.
- Read the session's temporary directory with `env.get("uzzo.dirs.tmp")`. The server creates it on first tool use and removes it when the session ends.

Instances are separate per MCP session and are created lazily on the session's first tool call. They are discarded when the session ends or the agent registers again. Do not use the `Path` or a directory name as a substitute for an approved grant.

## Sandbox permissions

The sandbox applies whenever tool code is on the call stack, including when a tool calls JDK or library code. `doPrivileged` does not bypass it. Grants are approved for one agent session and do not carry over to another session.

### Never allowed, even with a grant

- Start an external process, exit the JVM, replace the security manager, load native libraries, or register shutdown hooks.
- Read or change general system properties or environment variables through the standard APIs. A small set of network settings is readable by the JDK to support an approved internet request. Use the injected `DotEnv` for server-approved tool settings instead.
- Create or access class loaders directly, change the context class loader, or use reflection to suppress access checks. Narrow class-loader and reflection permissions needed internally by the JDK are allowed only when the JDK asks for them.
- Manage JMX or logging, or redirect the standard streams.
- Execute files, open listening sockets, accept connections, or use Unix-domain sockets. Filesystem `rw` grants do not permit execution; HTTP/HTTPS grants do not permit listening or accepting.

### Requires an approved grant

- **Filesystem:** `fs:r:/work/project` allows reading and listing under that directory. `fs:rw:/work/project` also allows writing and deleting. Access is confined to the canonical granted path; traversal and links that lead outside it are denied. Executing files is never allowed.
- **Network:** `http:r:/` allows connections to any host on port 80; `https:r:/` allows connections to any host on port 443. Other ports and schemes remain denied. The `r`, `w`, or `rw` mode is accepted but not enforced, so an internet grant allows both sending and receiving.
- **File ownership:** `userinfo:r:/` allows looking up the user and group that own files (`RuntimePermission accessUserInformation`), for example for Git tools. It gives names only; the file itself still needs an `fs` grant.

The person approves or denies requested grants. An `ASK` grant prompts when the tool first needs that access during each call; session and duration grants remain active only for their approved lifetime. A grant for one session never authorizes another session. The `Path` passed to a tool constructor and `uzzo.dirs.project` identify the agent's base directory but do not grant access to it.

### Available without a grant

- Ordinary in-memory computation and normal JDK operations such as string processing, regular expressions, date formatting, and random-number generation.
- Reading class and JAR files needed to load JDK, server-classpath, and tool classes, including resources packaged in the tool's own JAR. This does not allow reading arbitrary files from the machine.
- Reading, writing, and deleting files in the session's own `uzzo.dirs.tmp` directory. It is isolated per session and removed when that session ends.
- Reading server-provided settings through the injected `DotEnv`: a tool asks for a setting such as `api_key`, which resolves only under `uzzo.tools.*`, plus the session-specific `uzzo.dirs.project` and `uzzo.dirs.tmp` values.
- Starting threads owned by the tool. They remain subject to the same sandbox rules; controlling other threads is denied, and a thread that outlives its call does not keep call-scoped grants.

“Available without a grant” means the sandbox does not require user approval; it does not imply a CPU or memory quota. Request only the access the tool needs and handle denied operations as normal tool failures. See [the agent client guide](client-library.md) for session registration and grant approval.
