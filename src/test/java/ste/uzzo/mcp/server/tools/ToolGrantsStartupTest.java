package ste.uzzo.mcp.server.tools;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import ste.uzzo.mcp.server.UzzoMcpApplication;
import ste.uzzo.mcp.server.sandbox.ToolGrants;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** The grants file is read when the server starts (sandbox/US-000039). */
@ExtendWith(OutputCaptureExtension.class)
class ToolGrantsStartupTest {

    @TempDir
    Path work;

    private SpringApplicationBuilder server(Path grants) {
        return new SpringApplicationBuilder(UzzoMcpApplication.class)
            .web(WebApplicationType.SERVLET)
            .properties("server.port=0", "uzzo.tools.dir=" + work.resolve("tools"), "uzzo.tools.grants-file=" + grants);
    }

    @Test
    void the_server_starts_with_a_valid_file() throws Exception {
        Path grants = Files.writeString(work.resolve("grants.json"),
            "// ok\n{ \"my-tools.jar!com.example.ReportTool\": { \"varenv\": { \"r\": [\"HOME\"] } } }");

        try (ConfigurableApplicationContext context = server(grants).run()) {
            then(context.getBean(ToolGrants.class).mayRead("my-tools.jar!com.example.ReportTool", "varenv", "HOME")).isTrue();
        }
    }

    @Test
    void the_server_starts_without_a_file() {
        try (ConfigurableApplicationContext context = server(work.resolve("missing.json")).run()) {
            then(context.getBean(ToolGrants.class).tools()).isEmpty();
        }
    }

    @Test
    void an_entry_for_a_tool_that_is_not_there_is_warned_about(CapturedOutput output) throws Exception {
        Path grants = Files.writeString(work.resolve("grants.json"), "{ \"gone.jar!com.example.Gone\": {} }");

        try (ConfigurableApplicationContext context = server(grants).run()) {
            then(output.getAll()).contains("WARN").contains("gone.jar!com.example.Gone");
        }
    }

    @Test
    void the_server_does_not_start_with_an_invalid_file() throws Exception {
        Path grants = Files.writeString(work.resolve("grants.json"), "{ not json");

        thenThrownBy(() -> server(grants).run())
            .hasStackTraceContaining(grants.toString());
    }
}
