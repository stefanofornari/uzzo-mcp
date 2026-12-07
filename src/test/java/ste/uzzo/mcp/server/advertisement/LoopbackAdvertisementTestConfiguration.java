package ste.uzzo.mcp.server.advertisement;

import ste.uzzo.mcp.MdnsTestSupport;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
public class LoopbackAdvertisementTestConfiguration {

    @Bean
    @Primary
    JmDnsFactory loopbackJmDnsFactory() {
        return MdnsTestSupport::create;
    }
}
