package org.opencommerce.notification.integration.resend;

import java.time.Duration;
import java.util.Base64;
import org.opencommerce.notification.config.EmailProperties;
import org.opencommerce.notification.integration.EmailSender;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "opencommerce.email", name = "provider", havingValue = "resend")
class ResendEmailConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    @Bean
    EmailSender resendEmailSender(EmailProperties emailProperties) {
        EmailProperties.Resend resendProperties = emailProperties.resend();
        requireNonBlank(resendProperties.apiKey(), "opencommerce.email.resend.api-key");
        requireNonBlank(resendProperties.webhookSecret(), "opencommerce.email.resend.webhook-secret");
        requireBase64(resendProperties.webhookSecret(), "opencommerce.email.resend.webhook-secret");

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return new ResendEmailSender(RestClient.builder().requestFactory(requestFactory), resendProperties);
    }

    private static void requireBase64(String value, String propertyName) {
        String encoded = value.startsWith("whsec_") ? value.substring("whsec_".length()) : value;
        try {
            Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Invalid property: " + propertyName);
        }
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required property: " + propertyName);
        }
    }
}
