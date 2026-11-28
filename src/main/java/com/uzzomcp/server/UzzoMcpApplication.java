package com.uzzomcp.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * UzzoMCP Server entry point: an MCP server exposed over Streamable HTTP.
 */
@SpringBootApplication(proxyBeanMethods = false)
public final class UzzoMcpApplication {

    private UzzoMcpApplication() {
    }

    public static void main(String[] args) {
        SpringApplication.run(UzzoMcpApplication.class, args);
    }
}
