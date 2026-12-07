package ste.uzzo.mcp.server.advertisement;

import java.io.IOException;
import java.net.NetworkInterface;
import java.util.Arrays;
import java.util.Collections;
import java.util.function.Predicate;
import javax.jmdns.JmDNS;
import javax.jmdns.ServiceInfo;

/** Helpers of the advertisement tests: is there multicast, and what is advertised. */
final class Network {

    private Network() {
    }

    /** True when a non-loopback, up interface with an address supports multicast. */
    static boolean hasMulticast() {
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

    /** The services of type {@code _mcp._tcp.local.} seen by {@code client} that satisfy {@code filter}. */
    static ServiceInfo[] advertised(JmDNS client, Predicate<ServiceInfo> filter) {
        return Arrays.stream(client.list(ServiceAdvertiser.SERVICE_TYPE, 3000)).filter(filter).toArray(ServiceInfo[]::new);
    }

    /** Waits up to {@code seconds} for the advertised services with {@code port} to number {@code count}. */
    static ServiceInfo[] waitForPort(JmDNS client, int port, int count, int seconds) throws InterruptedException {
        long end = System.nanoTime() + seconds * 1_000_000_000L;
        ServiceInfo[] found;
        do {
            found = advertised(client, s -> s.getPort() == port);
            if (found.length == count) {
                return found;
            }
            Thread.sleep(200);
        } while (System.nanoTime() < end);
        return found;
    }
}
