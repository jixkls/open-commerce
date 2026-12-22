package org.opencommerce.notification.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Import(TestcontainersConfiguration.class)
class EmailLogRepositoryIT {

    @Autowired
    EmailLogRepository emailLogRepository;

    @AfterEach
    void tearDown() {
        emailLogRepository.deleteAll();
    }

    @Test
    void savesQueuedLogWithIdAndTimestamps() {
        EmailLog saved = emailLogRepository.saveAndFlush(new EmailLog("a@example.com", "welcome", "a:resend:1"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getStatus()).isEqualTo(EmailStatus.QUEUED);
    }

    @Test
    void rejectsDuplicateIdempotencyKey() {
        emailLogRepository.saveAndFlush(new EmailLog("a@example.com", "welcome", "a:resend:1"));

        assertThatThrownBy(() -> emailLogRepository.saveAndFlush(new EmailLog("b@example.com", "welcome", "a:resend:1")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsByProviderId() {
        EmailLog emailLog = new EmailLog("a@example.com", "welcome", "a:resend:1");
        emailLog.markSent("provider-123");
        emailLogRepository.saveAndFlush(emailLog);

        assertThat(emailLogRepository.findByProviderId("provider-123")).isPresent();
        assertThat(emailLogRepository.findByProviderId("other")).isEmpty();
    }

    @Test
    void countsKeysByPrefix() {
        emailLogRepository.saveAndFlush(new EmailLog("a@example.com", "welcome", "a:resend:2"));
        emailLogRepository.saveAndFlush(new EmailLog("a@example.com", "welcome", "a:resend:3"));
        emailLogRepository.saveAndFlush(new EmailLog("a@example.com", "welcome", "b:resend:1"));

        assertThat(emailLogRepository.countByIdempotencyKeyStartingWith("a:resend:")).isEqualTo(2);
    }
}
