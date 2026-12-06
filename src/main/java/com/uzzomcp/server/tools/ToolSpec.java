package com.uzzomcp.server.tools;

import java.nio.file.Path;

/** A tool found in a jar at startup: where it is, not an instance of it (tools/US-000029). */
record ToolSpec(Path jar, String className, String methodName, String name, String description) {
}
