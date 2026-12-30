package org.opencommerce.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "opencommerce.email")
public record EmailProperties(
        @DefaultValue("smtp") String provider,
        String from,
        @DefaultValue Resend resend) {

    public record Resend(
            @DefaultValue("https://api.resend.com") String baseUrl,
            String apiKey,
            String webhookSecret) {
    }
}
