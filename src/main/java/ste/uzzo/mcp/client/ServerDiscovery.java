package ste.uzzo.mcp.client;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.jmdns.JmDNS;
import javax.jmdns.ServiceEvent;
import javax.jmdns.ServiceInfo;
import javax.jmdns.ServiceListener;

/**
 * Finds UzzoMCP servers on the local network with mDNS/DNS-SD (discovery/US-000014).
 * <p>
 * It browses {@code _mcp._tcp.local.}, collects the answers until the timeout elapses and
 * returns them, so a call always takes the full timeout. It does not connect to the servers.
 * Multicast stays within the local network segment: where it is blocked (some VPNs,
 * containers, guest networks) nothing is found, and an explicit URL has to be used.
 */
public final class ServerDiscovery {

    /** The DNS-SD service type browsed. */
    public static final String SERVICE_TYPE = "_mcp._tcp.local.";

    /** The timeout used when the caller gives none. */
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(3);

    private static final String DEFAULT_PATH = "/mcp";

    private ServerDiscovery() {
    }

    /** All the servers found within {@link #DEFAULT_TIMEOUT}; empty when there are none. */
    public static List<DiscoveredServer> discover() {
        return discover(DEFAULT_TIMEOUT);
    }

    /**
     * All the servers found within {@code timeout}; empty when there are none.
     *
     * @throws IllegalArgumentException if the timeout is null, zero or negative
     * @throws DiscoveryException       if the network cannot be browsed
     */
    public static List<DiscoveredServer> discover(Duration timeout) {
        return discover(timeout, JmDNS::create);
    }

    static List<DiscoveredServer> discover(Duration timeout, InetAddress address) {
        return discover(timeout, () -> JmDNS.create(address));
    }

    private static List<DiscoveredServer> discover(Duration timeout, JmDnsCreator creator) {
        long millis = millis(timeout);

        Map<String, ServiceInfo> found = new ConcurrentHashMap<>();
        Set<String> seen = ConcurrentHashMap.newKeySet();
        try (JmDNS jmdns = creator.create()) {
            ServiceListener listener = new ServiceListener() {
                @Override
                public void serviceAdded(ServiceEvent event) {
                    seen.add(event.getName());
                    ServiceInfo info = event.getInfo();
                    if (info != null && info.hasData()) {
                        found.put(event.getName(), info);
                    } else {
                        // persistent: the answer is delivered to serviceResolved (as JmDNS's own collector does)
                        jmdns.requestServiceInfo(event.getType(), event.getName(), true);
                    }
                }

                @Override
                public void serviceRemoved(ServiceEvent event) {
                    seen.remove(event.getName());
                    found.remove(event.getName());
                }

                @Override
                public void serviceResolved(ServiceEvent event) {
                    found.put(event.getName(), event.getInfo());
                }
            };
            jmdns.addServiceListener(SERVICE_TYPE, listener);
            try {
                Thread.sleep(millis);

                // a server seen but not yet resolved gets one last, short chance to answer
                for (String name : seen) {
                    if (!found.containsKey(name)) {
                        ServiceInfo info = jmdns.getServiceInfo(SERVICE_TYPE, name, 1000);
                        if (info != null && info.hasData()) {
                            found.put(name, info);
                        }
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DiscoveryException("Discovery was interrupted", e);
            } finally {
                jmdns.removeServiceListener(SERVICE_TYPE, listener);
            }
        } catch (IOException e) {
            throw new DiscoveryException("Cannot browse the local network for " + SERVICE_TYPE + ": " + e, e);
        }

        List<DiscoveredServer> servers = new ArrayList<>();
        for (ServiceInfo info : found.values()) {
            servers.add(toServer(info));
        }
        servers.sort(Comparator.comparing(DiscoveredServer::name));
        return servers;
    }

    /**
     * At least one server: like {@link #discover(Duration)}, but failing when none is found.
     *
     * @throws ServerNotFoundException if no server answered within {@code timeout}
     */
    public static List<DiscoveredServer> discoverAtLeastOne(Duration timeout) {
        List<DiscoveredServer> servers = discover(timeout);
        return requireAtLeastOne(servers, timeout);
    }

    static List<DiscoveredServer> discoverAtLeastOne(Duration timeout, InetAddress address) {
        List<DiscoveredServer> servers = discover(timeout, address);
        return requireAtLeastOne(servers, timeout);
    }

    private static List<DiscoveredServer> requireAtLeastOne(List<DiscoveredServer> servers, Duration timeout) {
        if (servers.isEmpty()) {
            throw new ServerNotFoundException("No " + SERVICE_TYPE + " server answered within " + timeout.toMillis()
                + " ms. Multicast may be blocked on this network; connect with an explicit URL instead.");
        }
        return servers;
    }

    /** {@link #discoverAtLeastOne(Duration)} with {@link #DEFAULT_TIMEOUT}. */
    public static List<DiscoveredServer> discoverAtLeastOne() {
        return discoverAtLeastOne(DEFAULT_TIMEOUT);
    }

    private static long millis(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("The timeout must be positive: " + timeout);
        }
        return timeout.toMillis();
    }

    private static DiscoveredServer toServer(ServiceInfo info) {
        String path = info.getPropertyString("path");
        String version = info.getPropertyString("version");
        return new DiscoveredServer(
            info.getName(),
            hostOf(info),
            info.getPort(),
            path == null || path.isBlank() ? DEFAULT_PATH : path,
            version == null ? "" : version
        );
    }

    private static String hostOf(ServiceInfo info) {
        Inet4Address[] v4 = info.getInet4Addresses();
        if (v4.length > 0) {
            return v4[0].getHostAddress();
        }
        String[] addresses = info.getHostAddresses();
        if (addresses != null && addresses.length > 0) {
            return addresses[0];
        }
        return info.getServer();
    }

    @FunctionalInterface
    private interface JmDnsCreator {
        JmDNS create() throws IOException;
    }
}
