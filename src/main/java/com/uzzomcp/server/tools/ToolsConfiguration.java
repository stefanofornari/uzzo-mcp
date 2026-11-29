package com.uzzomcp.server.tools;

import java.nio.file.Path;
import java.util.List;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the tools found in the tools directory with Spring AI MCP.
 * <p>
 * The directory is {@code uzzo.tools.dir}, {@code ./tools} by default. The jars are read
 * once, at startup.
 */
@Configuration(proxyBeanMethods = false)
class ToolsConfiguration {

    @Bean
    ToolCallbackProvider toolJarsCallbackProvider(@Value("${uzzo.tools.dir:tools}") String toolsDirectory) {
        List<ToolCallback> tools = new ToolJarLoader(Path.of(toolsDirectory)).load();
        return () -> tools.toArray(new ToolCallback[0]);
    }
}
