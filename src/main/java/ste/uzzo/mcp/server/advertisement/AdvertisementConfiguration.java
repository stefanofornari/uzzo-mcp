package ste.uzzo.mcp.server.advertisement;

import java.net.InetAddress;
import java.net.UnknownHostException;

import javax.jmdns.JmDNS;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AdvertisementConfiguration {

    @Bean
    JmDnsFactory jmDnsFactory(@Value("${server.address:}") String bindAddress) {
        return hostName -> {
            if (bindAddress != null && !bindAddress.isBlank()) {
                try {
                    return JmDNS.create(InetAddress.getByName(bindAddress), hostName);
                } catch (UnknownHostException e) {
                    throw new IllegalArgumentException("Invalid bind address: " + bindAddress, e);
                }
            }
            return JmDNS.create(hostName);
        };
    }
}