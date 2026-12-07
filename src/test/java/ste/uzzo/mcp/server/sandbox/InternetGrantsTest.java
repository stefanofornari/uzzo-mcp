package ste.uzzo.mcp.server.sandbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.ToolCallback;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/**
 * A tool reaches the internet over http (port 80) or https (port 443), to any host, only when the
 * session has that grant (sandbox/US-000025). The sandbox sees sockets, not URLs, and the tests run
 * without the internet and without the right to open ports 80 and 443: the tool asks the sandbox
 * for the permission that a connection would need, through the real manager and with the real call
 * context. The requests of a real {@code HttpClient} and the permissions it asks for were
 * checked against local servers on ports 80 and 443 (see the notes of the story).
 */
@SuppressWarnings("removal") // the SecurityManager is deprecated for removal; the project targets Java 21
class InternetGrantsTest {

    @TempDir
    Path tools;

    private final MutableClock clock = new MutableClock("2026-12-03T10:00:00Z");
    private final SessionRegistry sessions = new SessionRegistry(clock, Duration.ofMinutes(30));
    private final GrantStore grants = new GrantStore(clock, sessions);

    @BeforeEach
    void install() {
        ActiveGrants.use(grants);
        new SandboxInstaller().install();
    }

    @AfterEach
    void uninstall() {
        System.setSecurityManager(null);
        ActiveGrants.clear();
    }

    @Test
    void https_grant_allows_connecting_to_any_host_on_port_443() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.SESSION);

        then(socket("S1", "example.com:443", "connect,resolve")).isEqualTo("allowed");
        then(socket("S1", "192.0.2.10:443", "connect,resolve")).isEqualTo("allowed");
        then(socket("S1", "[2001:db8::1]:443", "connect,resolve")).isEqualTo("allowed");
        then(socket("S1", "example.com", "resolve")).isEqualTo("allowed");
    }

    @Test
    void https_grant_does_not_allow_other_ports_or_http() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.SESSION);

        thenThrownBy(() -> socket("S1", "example.com:80", "connect,resolve")).hasMessageContaining("denied");
        thenThrownBy(() -> socket("S1", "example.com:8443", "connect,resolve")).hasMessageContaining("denied");
        thenThrownBy(() -> socket("S1", "example.com:1-65535", "connect,resolve")).hasMessageContaining("denied");
        thenThrownBy(() -> socket("S1", "example.com:443-8443", "connect,resolve")).hasMessageContaining("denied");
    }

    @Test
    void http_grant_allows_port_80_and_not_443() throws Exception {
        grants.add("S1", "http:r:/", Lifetime.SESSION);

        then(socket("S1", "example.com:80", "connect,resolve")).isEqualTo("allowed");
        thenThrownBy(() -> socket("S1", "example.com:443", "connect,resolve")).hasMessageContaining("denied");
    }

    @Test
    void listening_and_accepting_are_never_granted() throws Exception {
        grants.add("S1", "https:rw:/", Lifetime.SESSION);
        grants.add("S1", "http:rw:/", Lifetime.SESSION);

        thenThrownBy(() -> socket("S1", "localhost:443", "listen")).hasMessageContaining("denied");
        thenThrownBy(() -> socket("S1", "localhost:443", "accept,resolve")).hasMessageContaining("denied");
        thenThrownBy(() -> socket("S1", "localhost:1024-", "listen,resolve")).hasMessageContaining("denied");
        thenThrownBy(() -> run("S1", "Listen", "try (java.net.ServerSocket s = new java.net.ServerSocket(0)) { return \"listening\"; }"))
            .hasMessageContaining("denied");
    }

    @Test
    void a_request_through_the_http_client_follows_the_same_rules() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.SESSION);

        then(urlPermission("S1", "https://example.com/path", "GET:")).isEqualTo("allowed");
        then(urlPermission("S1", "https://example.com:443/path", "POST:Content-Type")).isEqualTo("allowed");
        thenThrownBy(() -> urlPermission("S1", "http://example.com/", "GET:")).hasMessageContaining("denied");
        thenThrownBy(() -> urlPermission("S1", "https://example.com:8443/", "GET:")).hasMessageContaining("denied");
    }

    @Test
    void a_real_http_client_request_to_another_port_is_denied() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.SESSION);

        thenThrownBy(() -> run("S1", "Request", """
            return java.net.http.HttpClient.newHttpClient()
                .send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("https://localhost:8443/")).build(),
                      java.net.http.HttpResponse.BodyHandlers.ofString()).body();
            """)).hasMessageContaining("denied");
    }

    @Test
    void what_the_jdk_asks_while_it_runs_a_request_is_allowed_only_with_a_grant() throws Exception {
        String[] measured = {
            "new java.net.NetPermission(\"getProxySelector\")",
            "new java.util.PropertyPermission(\"https.proxyHost\", \"read\")",
            "new java.util.PropertyPermission(\"http.nonProxyHosts\", \"read\")",
            "new java.util.PropertyPermission(\"jdk.httpclient.sendBufferSize\", \"read\")",
            "new java.util.PropertyPermission(\"jdk.tls.server.SignatureSchemes\", \"read\")",
            "new java.util.PropertyPermission(\"jsse.SSLEngine.acceptLargeFragments\", \"read\")",
            "new java.util.PropertyPermission(\"sun.net.inetaddr.ttl\", \"read\")",
            "new java.security.SecurityPermission(\"getProperty.networkaddress.cache.ttl\")",
            "new RuntimePermission(\"accessClassInPackage.sun.net.util\")",
            "new RuntimePermission(\"accessSystemModules\")",
        };
        for (String permission : measured) {
            thenThrownBy(() -> check("S0", permission)).as(permission).hasMessageContaining("denied");
        }

        grants.add("S1", "https:r:/", Lifetime.SESSION);

        for (String permission : measured) {
            then(check("S1", permission)).as(permission).isEqualTo("allowed");
        }
    }

    @Test
    void an_internet_grant_does_not_open_anything_else() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.SESSION);

        thenThrownBy(() -> check("S1", "new java.util.PropertyPermission(\"user.home\", \"read\")")).hasMessageContaining("denied");
        thenThrownBy(() -> check("S1", "new java.io.FilePermission(\"/etc/passwd\", \"read\")")).hasMessageContaining("denied");
        thenThrownBy(() -> check("S1", "new RuntimePermission(\"exitVM.0\")")).hasMessageContaining("denied");
        thenThrownBy(() -> run("S1", "Reflect", "return String.valueOf(String.class.getDeclaredMethods().length);"))
            .hasMessageContaining("denied"); // allowed for the JDK, never when the tool asks
    }

    @Test
    void without_a_grant_nothing_is_allowed() throws Exception {
        thenThrownBy(() -> socket("S0", "example.com:443", "connect,resolve")).hasMessageContaining("denied");
        thenThrownBy(() -> socket("S0", "example.com", "resolve")).hasMessageContaining("denied");
        thenThrownBy(() -> urlPermission("S0", "https://example.com/", "GET:")).hasMessageContaining("denied");
    }

    @Test
    void a_grant_of_another_session_does_not_apply() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.SESSION);
        sessions.touch("S2");

        thenThrownBy(() -> socket("S2", "example.com:443", "connect,resolve")).hasMessageContaining("denied");
    }

    @Test
    void an_expired_grant_does_not_apply() throws Exception {
        grants.add("S1", "https:r:/", Lifetime.DURATION, Duration.ofMinutes(10));
        then(socket("S1", "example.com:443", "connect,resolve")).isEqualTo("allowed");

        clock.advance(Duration.ofMinutes(11));
        sessions.touch("S1");

        thenThrownBy(() -> socket("S1", "example.com:443", "connect,resolve")).hasMessageContaining("denied");
    }

    @Test
    void a_malformed_grant_gives_no_access() throws Exception {
        grants.add("S1", "https:x:/", Lifetime.SESSION);
        grants.add("S1", "https://example.com", Lifetime.SESSION);
        grants.add("S1", "ftp:r:/", Lifetime.SESSION);
        grants.add("S1", "fs:ro:" + Files.createDirectories(tools.resolve("d")), Lifetime.SESSION);

        thenThrownBy(() -> socket("S1", "example.com:443", "connect,resolve")).hasMessageContaining("denied");
    }

    private String socket(String session, String name, String actions) throws Exception {
        return check(session, "new java.net.SocketPermission(\"" + name + "\", \"" + actions + "\")");
    }

    private String urlPermission(String session, String url, String actions) throws Exception {
        return check(session, "new java.net.URLPermission(\"" + url + "\", \"" + actions + "\")");
    }

    /** The tool asks the real manager, in the real call context, whether it may do what the permission stands for. */
    private String check(String session, String permission) throws Exception {
        return run(session, "Check", "System.getSecurityManager().checkPermission(" + permission + "); return \"allowed\";");
    }

    private String run(String session, String name, String body) throws Exception {
        Path jars = Files.createTempDirectory(tools, name);
        ToolCallback tool = SandboxTools.tool(jars, name, body);
        return tool.call("{}", SandboxTools.session(session));
    }
}
