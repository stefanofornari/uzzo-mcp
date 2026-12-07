package ste.uzzo.mcp.server.tools;

import java.nio.file.Path;
import java.util.List;

/** A tool found in a jar at startup: where it is, not an instance of it (tools/US-000029). */
record ToolSpec(Path jar, String className, String methodName, String name, String description,
        List<ToolParameter> parameters) {
    ToolSpec {
        parameters = List.copyOf(parameters);
    }
}
