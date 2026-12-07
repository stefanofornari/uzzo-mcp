package ste.uzzo.mcp.client;

import java.io.IOException;
import java.net.NetworkInterface;
import java.util.Collections;

import ste.uzzo.mcp.MdnsTestSupport;

/**
 * Multicast helpers of the client tests: is there multicast, and has an advertisement settled.
 */
final class MulticastNetwork {

    private MulticastNetwork() {
    }

    /**
     * Waits until servers advertised on {@code ports} are visible to a listener that was already running.
     * <p>
     * JmDNS answers the queries of a client that starts later only after it has finished announcing
     * a new service, which takes about four seconds; a test that starts a server and discovers it at once
     * would otherwise find nothing. Real servers are up long before a client looks for them.
     */
    static void awaitAdvertised(int... ports) throws Exception {
        java.util.Set<Integer> missing = new java.util.HashSet<>();
        for (int port : ports) {
            missing.add(port);
        }
        long end = System.nanoTime() + java.time.Duration.ofSeconds(20).toNanos();
        try (javax.jmdns.JmDNS observer = MdnsTestSupport.create()) {
            while (!missing.isEmpty() && System.nanoTime() < end) {
                for (javax.jmdns.ServiceInfo service : observer.list(ServerDiscovery.SERVICE_TYPE, 1000)) {
                    missing.remove(service.getPort());
                }
            }
        }
        if (!missing.isEmpty()) {
            throw new AssertionError("Not advertised after 20 seconds, ports: " + missing);
        }
    }

    static boolean available() {
        try {
            return Collections.list(NetworkInterface.getNetworkInterfaces()).stream().anyMatch(i -> {
                try {
                    return i.isUp() && !i.isLoopback() && i.supportsMulticast() && i.getInetAddresses().hasMoreElements();
                } catch (IOException e) {
                    return false;
                }
            });
        } catch (IOException e) {
            return false;
        }
    }
}
