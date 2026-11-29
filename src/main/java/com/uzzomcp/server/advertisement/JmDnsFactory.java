package com.uzzomcp.server.advertisement;

import java.io.IOException;

import javax.jmdns.JmDNS;

/**
 * Creates the JmDNS instance used to advertise the server. A bean, so that tests can make
 * the advertisement fail without a network that lacks multicast (transport/US-000012).
 */
@FunctionalInterface
interface JmDnsFactory {

    JmDNS create() throws IOException;
}
