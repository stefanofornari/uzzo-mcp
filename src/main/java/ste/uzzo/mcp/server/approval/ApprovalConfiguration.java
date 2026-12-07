package ste.uzzo.mcp.server.approval;

import ste.uzzo.mcp.server.sandbox.ActiveGrants;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The approver of the server: the dialog, unless another one is defined (server/US-000027). */
@Configuration(proxyBeanMethods = false)
class ApprovalConfiguration {

    @Bean
    @ConditionalOnMissingBean(AgentApprover.class)
    AgentApprover agentApprover() {
        SwingAgentApprover approver = new SwingAgentApprover();
        ActiveGrants.useApprover(approver); // also asked when a tool uses an ask-every-time grant (sandbox/US-000034)
        return approver;
    }
}
