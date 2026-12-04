package com.uzzomcp.server.approval;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The approver of the server: the dialog, unless another one is defined (server/US-000027). */
@Configuration(proxyBeanMethods = false)
class ApprovalConfiguration {

    @Bean
    @ConditionalOnMissingBean(AgentApprover.class)
    AgentApprover agentApprover() {
        return new SwingAgentApprover();
    }
}
