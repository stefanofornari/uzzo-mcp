package ste.uzzo.mcp.server.cli;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;
import picocli.CommandLine.UnmatchedArgumentException;
import ste.lazyjava.safe.Safe;

/**
 * The command line of the server: the basic startup options, declared once and documented
 * by the help text picocli generates from them.
 * <p>
 * Help ({@code -h}, {@code --help}, {@code /h}) and a wrong command line show the syntax
 * message and do not start the server. The accepted options are handed to the launcher as
 * Spring Boot arguments, so Spring sees nothing else.
 */
@Command(
    name = "uzzo-mcp",
    header = "UzzoMCP Server: an MCP server over Streamable HTTP that runs its tools in a sandbox.%n",
    description = "Starts the server. Its tools are the jars of the tools directory.",
    sortOptions = false,
    footerHeading = "%nExamples:%n",
    footer = {
        "  uzzo-mcp --server.port=8990",
        "  uzzo-mcp --uzzo.tools.dir=/opt/uzzo/tools",
        "  uzzo-mcp --server.address=192.168.1.144",
        "",
        "Other settings: config/application.properties, or -D options in JAVA_OPTS."
    },
    exitCodeListHeading = "%nExit codes:%n",
    exitCodeList = {
        "0:Help shown, or the server stopped normally",
        "2:Wrong command line"
    }
)
public final class StartupCommand implements Callable<Integer>, Safe {

    private static final int MAX_PORT = 65535;

    private final Consumer<String[]> launcher;

    @Spec
    private CommandSpec spec;

    private Integer port;
    private String toolsDirectory;
    private String address;

    @Option(names = {"-h", "--help", "/h"}, usageHelp = true, description = "Show this help and exit.")
    private boolean help;

    private StartupCommand(Consumer<String[]> launcher) {
        this.launcher = launcher;
    }

    /**
     * Builds the command line. {@code launcher} starts the server with the Spring Boot
     * arguments of the options given; it is called only when the command line is valid.
     */
    public static CommandLine commandLine(Consumer<String[]> launcher) {
        CommandLine commandLine = new CommandLine(new StartupCommand(launcher));
        commandLine.setParameterExceptionHandler(StartupCommand::showSyntax);
        // a failure to start the server is reported by Spring Boot itself: let it through
        commandLine.setExecutionExceptionHandler((exception, cmd, parseResult) -> {
            throw exception;
        });
        return commandLine;
    }

    @Option(
        names = "--server.port",
        paramLabel = "<port>",
        description = "Port of the MCP endpoint, from 0 to 65535 (default: a random free port)."
    )
    void setPort(int port) {
        if (port < 0 || port > MAX_PORT) {
            throw new ParameterException(
                spec.commandLine(),
                "Invalid value for option '--server.port': " + port + " (the port must be between 0 and " + MAX_PORT + ")"
            );
        }
        this.port = port;
    }

    @Option(
        names = "--uzzo.tools.dir",
        paramLabel = "<path>",
        description = "Directory of the tool jars (default: tools)."
    )
    void setToolsDirectory(String toolsDirectory) {
        this.toolsDirectory = toolsDirectory;
    }

    @Option(
        names = "--server.address",
        paramLabel = "<address>",
        description = "Network interface address to bind, also used for mDNS advertisement (default: all interfaces)."
    )
    void setAddress(String address) {
        this.address = address;
    }

    @Override
    public Integer call() {
        List<String> arguments = new ArrayList<>();
        safe(port, value -> arguments.add("--server.port=" + value));
        safe(address, value -> arguments.add("--server.address=" + value));
        safe(toolsDirectory, value -> arguments.add("--uzzo.tools.dir=" + value));

        launcher.accept(arguments.toArray(new String[0]));
        return 0;
    }

    /** The error, what picocli suggests for it, and always the syntax message. */
    private static int showSyntax(ParameterException exception, String[] args) {
        CommandLine commandLine = exception.getCommandLine();
        PrintWriter err = commandLine.getErr();

        err.println(exception.getMessage());
        if (exception instanceof UnmatchedArgumentException unmatched && !unmatched.getSuggestions().isEmpty()) {
            err.println("Possible solutions: " + String.join(", ", unmatched.getSuggestions()));
        }
        err.println();
        commandLine.usage(err);
        err.flush();

        return commandLine.getCommandSpec().exitCodeOnInvalidInput();
    }
}
