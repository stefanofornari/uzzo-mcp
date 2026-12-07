package ste.uzzo.mcp.server;

import java.util.ArrayList;
import java.util.List;

import ste.uzzo.mcp.server.sandbox.SandboxInstallationException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Verifies the order of the startup steps (sandbox/US-000004).
 */
class ServerStarterTest {

    private final List<String> steps = new ArrayList<>();

    @Test
    void sandbox_is_installed_before_the_server_starts() {
        ServerStarter starter = new ServerStarter(
            () -> steps.add("sandbox"),
            arguments -> steps.add("server " + String.join(" ", arguments))
        );

        starter.start(new String[] {"--server.port=0"});

        then(steps).containsExactly("sandbox", "server --server.port=0");
    }

    @Test
    void server_is_not_started_when_the_sandbox_cannot_be_installed() {
        ServerStarter starter = new ServerStarter(
            () -> {
                throw new SandboxInstallationException("no sandbox", null);
            },
            arguments -> steps.add("server")
        );

        thenThrownBy(() -> starter.start(new String[0])).isInstanceOf(SandboxInstallationException.class);
        then(steps).isEmpty();
    }
}
