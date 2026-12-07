package ste.uzzo.mcp.server.advertisement;

import java.io.IOException;

import javax.jmdns.JmDNS;

/**
 * Creates the JmDNS instance used to advertise the server. A bean, so that tests can make
 * the advertisement fail without a network that lacks multicast (transport/US-000012).
 */
@FunctionalInterface
interface JmDnsFactory {

    /**
     * @param hostName the host label for this server's records; it must be unique on the
     *                 machine, or two servers (or two JmDNS instances) there clash on it
     */
    JmDNS create(String hostName) throws IOException;
}
