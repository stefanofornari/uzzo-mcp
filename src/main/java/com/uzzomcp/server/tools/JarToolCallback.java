package com.uzzomcp.server.tools;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * A tool found in a tool jar: a method annotated with LangChain4j's {@code @Tool},
 * exposed to Spring AI MCP as a {@link ToolCallback}.
 * <p>
 * Only tools without parameters are supported for now.
 */
final class JarToolCallback implements ToolCallback {

    private static final String NO_PARAMETERS_SCHEMA =
        "{\"type\":\"object\",\"properties\":{},\"required\":[],\"additionalProperties\":false}";

    private final Object instance;
    private final Method method;
    private final ToolDefinition definition;

    JarToolCallback(Object instance, Method method, String name, String description) {
        this.instance = instance;
        this.method = method;
        this.definition = ToolDefinition.builder()
            .name(name)
            .description(description)
            .inputSchema(NO_PARAMETERS_SCHEMA)
            .build();
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definition;
    }

    @Override
    public String call(String toolInput) {
        try {
            Object result = method.invoke(instance);
            return result == null ? "" : result.toString();
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException(cause.getMessage(), cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Tool " + definition.name() + " is not accessible", e);
        }
    }

    /** The class the tool comes from; its code source is the tool jar. */
    Class<?> toolClass() {
        return method.getDeclaringClass();
    }
}
