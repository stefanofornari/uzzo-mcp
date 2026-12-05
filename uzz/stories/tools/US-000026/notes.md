# Notes — tools/US-000026

1. `AgentRegistration` holds the logic (validation, asking, binding, replacing) and is what the HTTP registration of `transport/US-000030` will call too; `RegisterAgentCallback` is only the MCP tool `register_agent` around it. It is a server tool, so it runs outside the sandbox.
2. Validation (`GrantSyntax`) runs before the person is asked and names the grant in the error. Nothing changes on an error.
3. A new registration revokes the grants of the session whatever the answer (a denial also replaces), then adds the accepted ones. A request with no grants binds the agent without asking.
4. The agent (name, id, base directory) is kept per session in `AgentRegistration.agent(sessionId)` and removed when the session ends. It is not yet passed to `CallContext` (agent id stays null) nor to the tools: base directory and per-session tool instances belong to `tools/US-000029`.
