package ste.uzzo.mcp.server.cli;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import picocli.CommandLine;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * Verifies the command line of the server (server/US-000019): the real picocli command,
 * with captured output and a launcher that records instead of starting the server.
 */
class StartupCommandTest {

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();
    private final List<List<String>> started = new ArrayList<>();

    @Test
    void help_prints_the_syntax_to_standard_output_and_does_not_start_the_server() {
        int status = run("--help");

        then(status).isEqualTo(0);
        then(out.toString())
            .contains("Usage: uzzo-mcp")
            .contains("--server.port=<port>")
            .contains("--uzzo.tools.dir=<path>")
            .contains("random free port")
            .contains("Examples:");
        then(err.toString()).isEmpty();
        then(started).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-h", "/h"})
    void short_and_slash_forms_of_help_show_the_same_syntax(String option) {
        int status = run(option);

        then(status).isEqualTo(0);
        then(out.toString()).contains("Usage: uzzo-mcp").contains("--server.port=<port>");
        then(started).isEmpty();
    }

    @Test
    void wrong_option_is_reported_with_a_suggestion_and_the_syntax() {
        int status = run("--server-port=8990");

        then(status).isEqualTo(2);
        then(err.toString())
            .contains("--server-port")
            .contains("--server.port")
            .contains("Usage: uzzo-mcp");
        then(out.toString()).isEmpty();
        then(started).isEmpty();
    }

    @Test
    void stray_argument_is_reported_with_the_syntax() {
        int status = run("8990");

        then(status).isEqualTo(2);
        then(err.toString()).contains("8990").contains("Usage: uzzo-mcp");
        then(started).isEmpty();
    }

    @Test
    void port_that_is_not_a_number_is_reported_with_the_syntax() {
        int status = run("--server.port=abc");

        then(status).isEqualTo(2);
        then(err.toString()).contains("--server.port").contains("abc").contains("Usage: uzzo-mcp");
        then(started).isEmpty();
    }

    @Test
    void port_out_of_range_is_reported_with_the_syntax() {
        int status = run("--server.port=70000");

        then(status).isEqualTo(2);
        then(err.toString()).contains("between 0 and 65535").contains("Usage: uzzo-mcp");
        then(started).isEmpty();
    }

    @Test
    void option_without_a_value_is_reported_with_the_syntax() {
        int status = run("--server.port");

        then(status).isEqualTo(2);
        then(err.toString()).contains("--server.port").contains("Usage: uzzo-mcp");
        then(started).isEmpty();
    }

    @Test
    void valid_options_start_the_server_with_the_matching_spring_arguments() {
        int status = run("--server.port=8990", "--uzzo.tools.dir=/opt/tools");

        then(status).isEqualTo(0);
        then(started).containsExactly(List.of("--server.port=8990", "--uzzo.tools.dir=/opt/tools"));
        then(err.toString()).isEmpty();
    }

    @Test
    void server_address_is_accepted_with_equals_or_space_and_passed_to_spring() {
        then(run("--server.address=192.168.1.176")).isEqualTo(0);
        then(run("--server.address", "192.168.1.176", "--server.port=8990")).isEqualTo(0);

        then(started).containsExactly(
            List.of("--server.address=192.168.1.176"),
            List.of("--server.port=8990", "--server.address=192.168.1.176")
        );
        then(err.toString()).isEmpty();
    }

    @Test
    void help_documents_the_server_address_option() {
        run("--help");

        then(out.toString()).contains("--server.address=<address>");
    }

    @Test
    void port_zero_means_a_random_port_and_is_accepted() {
        int status = run("--server.port=0");

        then(status).isEqualTo(0);
        then(started).containsExactly(List.of("--server.port=0"));
    }

    @Test
    void no_options_start_the_server_with_no_arguments_so_the_defaults_apply() {
        int status = run();

        then(status).isEqualTo(0);
        then(started).containsExactly(List.of());
    }

    private int run(String... args) {
        CommandLine commandLine = StartupCommand.commandLine(arguments -> started.add(List.of(arguments)));
        commandLine.setOut(new PrintWriter(out));
        commandLine.setErr(new PrintWriter(err));
        return commandLine.execute(args);
    }
}
