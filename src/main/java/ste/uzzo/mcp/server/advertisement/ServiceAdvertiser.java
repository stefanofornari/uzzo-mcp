package ste.uzzo.mcp.server.advertisement;

import java.util.Map;

import javax.jmdns.JmDNS;
import javax.jmdns.ServiceInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * Advertises the server on the local network with mDNS/DNS-SD (transport/US-000011).
 * <p>
 * Service type {@code _mcp._tcp.local.}; the SRV record holds the port the server really
 * listens on, the TXT record the MCP endpoint {@code path} and the server {@code version}.
 * The service is announced once the server is listening and withdrawn at shutdown.
 * <p>
 * Advertising is a convenience: when it cannot start, the server runs anyway and a
 * warning is logged (transport/US-000012).
 */
@Component
class ServiceAdvertiser implements ApplicationListener<ApplicationReadyEvent>, DisposableBean {

    static final String SERVICE_TYPE = "_mcp._tcp.local.";
    static final String INSTANCE_NAME = "uzzo-mcp-server";

    private static final Logger LOG = LoggerFactory.getLogger(ServiceAdvertiser.class);

    private final String path;
    private final String version;
    private final JmDnsFactory factory;

    private JmDNS jmdns;

    ServiceAdvertiser(
        @Value("${spring.ai.mcp.server.streamable-http.mcp-endpoint:/mcp}") String path,
        @Value("${spring.ai.mcp.server.version:unknown}") String version,
        JmDnsFactory factory
    ) {
        this.path = path;
        this.version = version;
        this.factory = factory;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        Integer port = event.getApplicationContext().getEnvironment().getProperty("local.server.port", Integer.class);
        if (port == null) {
            LOG.warn("The server is not advertised on the local network: its port is unknown");
            return;
        }
        advertise(port);
    }

    /** Announces the server on {@code port}; never throws, a failure is logged as a warning. */
    synchronized void advertise(int port) {
        try {
            // the host label is made of the port, so that servers on one machine never clash on the host name
            jmdns = factory.create("uzzo-mcp-" + port);
            ServiceInfo service = ServiceInfo.create(SERVICE_TYPE, INSTANCE_NAME, port, 0, 0,
                Map.of("path", path, "version", version));
            jmdns.registerService(service);
            LOG.info("Advertised on the local network as \"{}\" ({}) on port {}", service.getName(), SERVICE_TYPE, port);
        } catch (Exception e) {
            LOG.warn("The server is not advertised on the local network: {}", e.toString());
            LOG.debug("Advertisement failure", e);
            close();
        }
    }

    @Override
    public synchronized void destroy() {
        close();
    }

    private void close() {
        if (jmdns == null) {
            return;
        }
        try {
            jmdns.unregisterAllServices();
            jmdns.close();
        } catch (Exception e) {
            LOG.warn("The advertisement could not be withdrawn cleanly: {}", e.toString());
        } finally {
            jmdns = null;
        }
    }
}
