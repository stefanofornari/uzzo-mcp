package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenCode;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * Verifies the installation of the SecurityManager (sandbox/US-000004).
 * <p>
 * Needs the JVM flag {@code -Djava.security.manager=allow}, which Maven Surefire sets.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class SandboxInstallerTest {

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
    }

    @Test
    void custom_security_manager_is_installed() {
        then(System.getSecurityManager()).isNull();

        new SandboxInstaller().install();

        then(System.getSecurityManager()).isInstanceOf(SandboxSecurityManager.class);
    }

    @Test
    void installing_again_keeps_the_installed_manager() {
        SandboxInstaller installer = new SandboxInstaller();
        installer.install();
        SecurityManager first = System.getSecurityManager();

        installer.install();

        then(System.getSecurityManager()).isSameAs(first);
    }

    @Test
    void installed_manager_does_not_restrict_non_network_operations_of_server_code() throws Exception {
        new SandboxInstaller().install();

        Path file = Files.createTempFile("sandbox-", ".txt");
        thenCode(() -> {
            Files.writeString(file, "hello");
            Files.readString(file);
            Files.delete(file);
            System.setProperty("uzzo.sandbox.test", "1");
            System.clearProperty("uzzo.sandbox.test");
        }).doesNotThrowAnyException();
    }

    @Test
    void installation_that_the_jvm_refuses_fails_naming_the_flag() {
        SandboxInstaller installer = new SandboxInstaller(
            manager -> {
                throw new UnsupportedOperationException("The Security Manager is deprecated and will be removed in a future release");
            },
            () -> null
        );

        thenThrownBy(installer::install)
            .isInstanceOf(SandboxInstallationException.class)
            .hasMessageContaining("-Djava.security.manager=allow")
            .hasCauseInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void installation_denied_by_an_existing_manager_fails_too() {
        AtomicReference<SecurityManager> attempted = new AtomicReference<>();
        SandboxInstaller installer = new SandboxInstaller(
            manager -> {
                attempted.set(manager);
                throw new SecurityException("denied");
            },
            () -> null
        );

        thenThrownBy(installer::install)
            .isInstanceOf(SandboxInstallationException.class)
            .hasCauseInstanceOf(SecurityException.class);
        then(attempted.get()).isInstanceOf(SandboxSecurityManager.class);
    }
}
