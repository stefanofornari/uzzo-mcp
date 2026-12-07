package ste.uzzo.mcp.server;

import ste.uzzo.mcp.server.cli.StartupCommand;
import ste.uzzo.mcp.server.sandbox.SandboxInstallationException;
import ste.uzzo.mcp.server.sandbox.SandboxInstaller;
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
     * Handles the command line first (help, wrong options), then installs the sandbox and
     * only then starts the server. A running server keeps the JVM alive, so only a failure
     * exits here.
     */
    public static void main(String[] args) {
        ServerStarter starter = new ServerStarter(new SandboxInstaller()::install, UzzoMcpApplication::run);

        int status;
        try {
            status = StartupCommand.commandLine(starter::start).execute(args);
        } catch (SandboxInstallationException e) {
            System.err.println(e.getMessage());
            status = 1;
        }

        if (status != 0) {
            System.exit(status);
        }
    }

    private static void run(String[] arguments) {
        // not headless: the approval dialog (server/US-000027) is a desktop window
        new org.springframework.boot.builder.SpringApplicationBuilder(UzzoMcpApplication.class)
            .headless(false).run(arguments);
    }
}
