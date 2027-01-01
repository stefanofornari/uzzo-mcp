package ste.uzzo.mcp.server.tools;

import java.lang.reflect.InvocationTargetException;

import java.util.UUID;

import ste.uzzo.mcp.server.sandbox.CallContext;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.lazyjava.safe.Safe;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * A tool found in a tool jar: a method annotated with LangChain4j's {@code @Tool},
 * exposed to Spring AI MCP as a {@link ToolCallback}.
 */
final class JarToolCallback implements ToolCallback, Safe {

    private final ToolSpec spec;
    private final SessionTools tools;
    private final ToolDefinition definition;
    private final SessionRegistry sessions;
    private final AgentRegistration agents;

    JarToolCallback(ToolSpec spec, SessionTools tools, SessionRegistry sessions, AgentRegistration agents) {
        this.sessions = sessions;
        this.agents = agents;
        this.spec = spec;
        this.tools = tools;
        this.definition = ToolDefinition.builder()
            .name(spec.name())
            .description(spec.description())
            .inputSchema(ToolParameters.schema(spec.parameters()))
            .build();
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definition;
    }

    /**
     * Calls the tool and logs the call. A denied or failed call throws an exception whose
     * message is for the client (Spring AI MCP sends it as a tool error): it names the tool
     * and gives the message of the failure, never a stack trace. The cause, kept on the
     * exception, and the stack trace go to the log only.
     */
    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    /**
     * Runs the tool inside the call context (sandbox/US-000022): the MCP session id comes
     * from the exchange Spring AI MCP puts in the tool context.
     */
    @Override
    public String call(String toolInput, ToolContext toolContext) {
        String name = definition.name();
        long start = System.nanoTime();
        ToolCallLogger.started(name);
        java.util.concurrent.ScheduledFuture<?> watch = ToolCallLogger.watch(name, Thread.currentThread(), start);

        String sessionId = sessionId(toolContext);
        safe(sessions, registry -> registry.touch(sessionId));

        AgentRegistration.Agent agent = agents == null ? null : agents.agent(sessionId).orElse(null);
        try (CallContext ignored = CallContext.begin(sessionId, agent == null ? null : agent.id(),
                UUID.randomUUID().toString(), agent == null ? null : agent.name(), name, toolInput)) {
            SessionTools.Bound bound = tools.bound(sessionId, spec); // created now, for this session, in its call context
            Object[] arguments = ToolParameters.arguments(toolInput, bound.method(), spec.parameters());
            Object result = bound.method().invoke(bound.instance(), arguments);
            ToolCallLogger.finished(name, ToolCallLogger.Status.OK, start, null);
            return result == null ? "" : result.toString();
        } catch (ToolParameters.InvalidArgumentsException e) {
            ToolCallLogger.failure(name, e);
            ToolCallLogger.finished(name, ToolCallLogger.Status.FAILED, start, e.getMessage());
            throw new IllegalStateException("Tool " + name + ": invalid arguments: " + e.getMessage(), e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw failure(name, start, cause);
        } catch (ReflectiveOperationException | java.io.IOException | LinkageError e) {
            throw failure(name, start, e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e);
        } catch (RuntimeException | Error e) { // anything else would leave the call without an end in the log
            throw failure(name, start, e);
        } finally {
            watch.cancel(false);
        }
    }

    private static String sessionId(ToolContext toolContext) {
        if (toolContext == null) {
            return null;
        }
        return McpToolUtils.getMcpExchange(toolContext).map(McpSyncServerExchange::sessionId).orElse(null);
    }

    private static IllegalStateException failure(String name, long start, Throwable cause) {
        SecurityException denial = denialIn(cause);
        if (denial != null) {
            ToolCallLogger.finished(name, ToolCallLogger.Status.DENIED, start, denial.getMessage());
            ToolCallLogger.denied(name, cause);
            return new IllegalStateException("Tool " + name + ": execution denied by the server's security policy: "
                + reasonOf(denial), cause);
        }
        ToolCallLogger.failure(name, cause);
        ToolCallLogger.finished(name, ToolCallLogger.Status.FAILED, start, cause.getClass().getName() + ": " + cause.getMessage());
        return new IllegalStateException("Tool " + name + ": execution failed: " + reasonOf(cause), cause);
    }

    /** What the client is told of a failure: the message of the exception, on one line; no class name and no stack trace. */
    private static String reasonOf(Throwable error) {
        String message = error.getMessage();
        return ToolCallLogger.oneLine(message == null || message.isBlank() ? error.getClass().getSimpleName() : message);
    }

    /** A tool may wrap the denial in its own exception, so the whole cause chain is searched. */
    private static SecurityException denialIn(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SecurityException denial) {
                return denial;
            }
        }
        return null;
    }

    /** The class of the tool when no session calls it; its code source is the tool jar. */
    Class<?> toolClass() throws ReflectiveOperationException, java.io.IOException {
        return tools.type(null, spec);
    }
}
