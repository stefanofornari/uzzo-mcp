package ste.uzzo.mcp.server.sandbox;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The sessions and grants of the server. The idle timeout is {@code uzzo.sessions.idle-timeout}
 * (30 minutes by default).
 */
@Configuration(proxyBeanMethods = false)
class SessionConfiguration {

    @Bean
    Clock sessionClock() {
        return Clock.systemUTC();
    }

    @Bean(destroyMethod = "close")
    SessionRegistry sessionRegistry(Clock sessionClock, @Value("${uzzo.sessions.idle-timeout:30m}") Duration idleTimeout) {
        return new SessionRegistry(sessionClock, idleTimeout);
    }

    @Bean
    GrantStore grantStore(Clock sessionClock, SessionRegistry sessionRegistry) {
        GrantStore grants = new GrantStore(sessionClock, sessionRegistry);
        ActiveGrants.use(grants); // the SecurityManager, installed before Spring, finds the grants here
        return grants;
    }

    @Bean
    SessionEndFilter sessionEndFilter(SessionRegistry sessionRegistry,
            @Value("${spring.ai.mcp.server.streamable-http.mcp-endpoint:/mcp}") String endpoint) {
        return new SessionEndFilter(sessionRegistry, endpoint);
    }
}
