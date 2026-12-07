package ste.uzzo.mcp.server;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * Runs the real application in a separate JVM started without
 * {@code -Djava.security.manager=allow} (sandbox/US-000004).
 */
class StartWithoutSecurityManagerFlagTest {

    @Test
    void server_refuses_to_start_and_opens_no_endpoint_when_the_flag_is_missing() throws Exception {
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        Process process = new ProcessBuilder(
            java, "-cp", System.getProperty("java.class.path"), UzzoMcpApplication.class.getName(), "--server.port=0"
        ).redirectErrorStream(true).start();

        boolean finished = process.waitFor(60, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
        }
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        then(finished).as("the server must stop by itself").isTrue();
        then(process.exitValue()).isNotEqualTo(0);
        then(output).contains("-Djava.security.manager=allow");
        then(output).doesNotContain("Tomcat started").doesNotContain("MCP server listening");
    }
}
