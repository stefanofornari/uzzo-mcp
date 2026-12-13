# Users

Actors referenced by the `AS A [role]` clause of user stories. This list is authoritative: stories must not invent roles that are not listed here. Add a role only when the project genuinely has it.

- **MCP Client**: External AI agent or MCP host application (such as a LangChain4j client) that connects over Streamable HTTP to discover and invoke registered MCP tools.  
- **Server Administrator**: Operator who configures the server, puts tool jars in the tools directory, starts the JVM with `-Djava.security.manager=allow`, runs the UzzoMCP Server and, at its desktop, decides whether to grant the access that agents request (directories and internet) and for how long. In the server configuration, approves which environment variables and system properties each tool may access.  
- **Client Developer**: Developer who writes an MCP client application and uses the UzzoMCP client library to discover servers on the local network and to build a ready-to-use MCP client.  
- **Tool Developer**: Developer who implements tools as LangChain4j `@Tool`-annotated classes and packages them as jars to execute safely under the server's resource access policies.

### Keywords

- users  
- actors  
- personas  
- roles  
- uzzomcp