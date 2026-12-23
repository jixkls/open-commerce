package org.opencommerce.notification.entity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.opencommerce.notification.dto.EmailStatus;

class EmailLogTest {

    @Test
    void applyProviderStatusKeepsHigherStatus() {
        EmailLog emailLog = new EmailLog("ana@example.com", "TEST", "key-1");
        emailLog.markSent("email_123");

        assertThat(emailLog.applyProviderStatus(EmailStatus.DELIVERED, null)).isTrue();
        assertThat(emailLog.applyProviderStatus(EmailStatus.SENT, "ignored")).isFalse();

        assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.DELIVERED);
        assertThat(emailLog.getErrorMessage()).isNull();
    }

    @Test
    void applyProviderStatusSetsErrorMessageOnlyWhenProvided() {
        EmailLog emailLog = new EmailLog("ana@example.com", "TEST", "key-2");
        emailLog.markSent("email_456");

        emailLog.applyProviderStatus(EmailStatus.BOUNCED, "Mailbox does not exist");

        assertThat(emailLog.getStatus()).isEqualTo(EmailStatus.BOUNCED);
        assertThat(emailLog.getErrorMessage()).isEqualTo("Mailbox does not exist");
    }
}
