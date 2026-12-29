package org.opencommerce.notification.integration.resend;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.opencommerce.notification.integration.EmailSender;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.opencommerce.notification.config.EmailProperties;

class ResendEmailConfigTest {

    private final ApplicationContextRunner applicationContextRunner = new ApplicationContextRunner()
            .withUserConfiguration(ResendEmailConfig.class, PropertiesConfig.class)
            .withPropertyValues("opencommerce.email.provider=resend");

    @EnableConfigurationProperties(EmailProperties.class)
    static class PropertiesConfig {
    }

    @Test
    void missingApiKeyFailsStartup() {
        applicationContextRunner
                .withPropertyValues("opencommerce.email.resend.webhook-secret=whsec_test")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasStackTraceContaining("Missing required property: opencommerce.email.resend.api-key"));
    }

    @Test
    void missingWebhookSecretFailsStartup() {
        applicationContextRunner
                .withPropertyValues("opencommerce.email.resend.api-key=re_test")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasStackTraceContaining("Missing required property: opencommerce.email.resend.webhook-secret"));
    }

    @Test
    void invalidBase64WebhookSecretFailsStartupWithoutLeakingTheValue() {
        String invalidSecret = "whsec_not*base64!";
        applicationContextRunner
                .withPropertyValues("opencommerce.email.resend.api-key=re_test",
                        "opencommerce.email.resend.webhook-secret=" + invalidSecret)
                .run(context -> {
                    assertThat(context).hasFailed().getFailure()
                            .hasStackTraceContaining("Invalid property: opencommerce.email.resend.webhook-secret");
                    assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class);
                    assertThat(context.getStartupFailure().toString()).doesNotContain("not*base64");
                });
    }

    @Test
    void createsResendSenderWhenConfigured() {
        applicationContextRunner
                .withPropertyValues("opencommerce.email.resend.api-key=re_test",
                        "opencommerce.email.resend.webhook-secret=whsec_test")
                .run(context -> assertThat(context).hasSingleBean(EmailSender.class));
    }
}
