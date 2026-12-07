package ste.uzzo.mcp;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;

import javax.jmdns.JmDNS;

/** JmDNS helpers for tests that should not depend on the machine's LAN address. */
public final class MdnsTestSupport {

    public static final InetAddress LOOPBACK = loopbackAddress();

    private MdnsTestSupport() {
    }

    public static JmDNS create(String hostName) throws IOException {
        return JmDNS.create(LOOPBACK, hostName);
    }

    public static JmDNS create() throws IOException {
        return JmDNS.create(LOOPBACK);
    }

    private static InetAddress loopbackAddress() {
        try {
            return InetAddress.getByName("127.0.0.1");
        } catch (UnknownHostException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
