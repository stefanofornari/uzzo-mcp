package com.uzzomcp.client;

import java.io.IOException;
import java.net.NetworkInterface;
import java.util.Collections;

/** True when the machine has an up, non-loopback interface with an address that supports multicast. */
final class MulticastNetwork {

    private MulticastNetwork() {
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
