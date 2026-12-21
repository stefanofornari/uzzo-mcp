package ste.uzzo.mcp.server.tools;

/**
 * The supported schema metadata for a parameter of a {@code @Tool} method.
 * {@code elementType} is the element class of a {@code List} parameter and null otherwise.
 */
record ToolParameter(String name, String description, boolean required, Class<?> javaType, Class<?> elementType,
        String schemaType) {
}
