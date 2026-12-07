package ste.uzzo.mcp.server.tools;

/** The supported schema metadata for a parameter of a {@code @Tool} method. */
record ToolParameter(String name, String description, boolean required, Class<?> javaType, String schemaType) {
}
