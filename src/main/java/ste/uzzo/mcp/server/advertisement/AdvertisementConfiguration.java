package ste.uzzo.mcp.server.advertisement;

import javax.jmdns.JmDNS;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AdvertisementConfiguration {

    @Bean
    JmDnsFactory jmDnsFactory() {
        return JmDNS::create;
    }
}
