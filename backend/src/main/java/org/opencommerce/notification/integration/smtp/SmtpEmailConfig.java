package org.opencommerce.notification.integration.smtp;

import org.opencommerce.notification.integration.EmailSender;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "opencommerce.email", name = "provider", havingValue = "smtp", matchIfMissing = true)
class SmtpEmailConfig {

    @Bean
    EmailSender smtpEmailSender(ObjectProvider<JavaMailSender> javaMailSenderProvider) {
        JavaMailSender javaMailSender = javaMailSenderProvider.getIfAvailable();
        if (javaMailSender == null) {
            throw new IllegalStateException("Missing required property: spring.mail.host");
        }
        return new SmtpEmailSender(javaMailSender);
    }
}
