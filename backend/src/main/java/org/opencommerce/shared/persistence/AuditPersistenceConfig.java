package org.opencommerce.shared.persistence;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class AuditPersistenceConfig {

    @Bean
    @ConditionalOnMissingBean(CurrentActorProvider.class)
    CurrentActorProvider systemActorProvider() {
        return new SystemActorProvider();
    }
}
