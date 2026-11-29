package com.uzzomcp.server;

import com.uzzomcp.server.cli.StartupCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * UzzoMCP Server entry point: an MCP server exposed over Streamable HTTP.
 */
@SpringBootApplication(proxyBeanMethods = false)
public final class UzzoMcpApplication {

    private UzzoMcpApplication() {
    }

    /**
     * Handles the command line first (help, wrong options) and starts the server only
     * when it is valid. A running server keeps the JVM alive, so only a failure exits here.
     */
    public static void main(String[] args) {
        int status = StartupCommand.commandLine(UzzoMcpApplication::start).execute(args);
        if (status != 0) {
            System.exit(status);
        }
    }

    private static void start(String[] arguments) {
        SpringApplication.run(UzzoMcpApplication.class, arguments);
    }
}
