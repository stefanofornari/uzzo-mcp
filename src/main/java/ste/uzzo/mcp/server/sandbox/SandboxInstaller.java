package ste.uzzo.mcp.server.sandbox;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Puts the server's {@link SandboxSecurityManager} in place.
 * <p>
 * {@code -Djava.security.manager=allow} only permits installing a manager at runtime; this
 * class does the installation. When it is not possible (flag missing, or Java 24 and later,
 * where the SecurityManager is permanently disabled) it fails, so the server never runs
 * unsandboxed.
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
public final class SandboxInstaller {

    static final String CANNOT_INSTALL = "The SecurityManager cannot be installed, so the server does not start. "
        + "Run it on Java 21 with -Djava.security.manager=allow "
        + "(the SecurityManager is permanently disabled from Java 24).";

    private final Consumer<SecurityManager> setter;
    private final Supplier<SecurityManager> current;

    public SandboxInstaller() {
        this(System::setSecurityManager, System::getSecurityManager);
    }

    /** For tests, to simulate a JVM that refuses the installation. */
    SandboxInstaller(Consumer<SecurityManager> setter, Supplier<SecurityManager> current) {
        this.setter = setter;
        this.current = current;
    }

    /**
     * Installs the manager unless it is already installed.
     *
     * @throws SandboxInstallationException when the JVM does not allow the installation
     */
    public void install() {
        if (current.get() instanceof SandboxSecurityManager) {
            return;
        }

        // what the JDK initialises on first use must not happen under a tool, see JdkWarmup
        JdkWarmup.run();
        ToolDomainPolicy.install();

        try {
            setter.accept(new SandboxSecurityManager());
        } catch (UnsupportedOperationException | SecurityException e) {
            throw new SandboxInstallationException(CANNOT_INSTALL, e);
        }
    }
}
