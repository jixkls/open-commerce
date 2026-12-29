package org.opencommerce.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.notification.EmailService;
import org.opencommerce.notification.dto.EmailLogView;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.mapper.EmailLogMapperImpl;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

class SentEmailAdminServiceTest {

    private static final String TEMPLATE = "TEST";
    private static final String RECIPIENT = "customer@example.com";
    private static final String BASE_KEY = "test:abc";
    private static final String RESEND_PREFIX = "test:abc:resend:";
    private static final UUID ORIGINAL_ID = UUID.randomUUID();

    private EmailLogRepository emailLogRepository;
    private EmailService emailService;
    private EmailComposerRegistry emailComposerRegistry;
    private AdminAuditLog adminAuditLog;
    private SentEmailAdminService sentEmailAdminService;

    @BeforeEach
    void setUp() {
        emailLogRepository = mock(EmailLogRepository.class);
        emailService = mock(EmailService.class);
        adminAuditLog = mock(AdminAuditLog.class);
        emailComposerRegistry = mock(EmailComposerRegistry.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        sentEmailAdminService = new SentEmailAdminService(emailLogRepository, new EmailLogMapperImpl(),
                emailService, emailComposerRegistry, adminAuditLog, transactionManager);
        when(emailLogRepository.findById(ORIGINAL_ID))
                .thenReturn(Optional.of(new EmailLog(RECIPIENT, TEMPLATE, BASE_KEY)));
    }

    private static DataIntegrityViolationException violationOf(String constraintName) {
        return new DataIntegrityViolationException("duplicate",
                new ConstraintViolationException("duplicate", new SQLException(), constraintName));
    }

    @Test
    void concurrentResendThatLostTheKeyTakesTheNextNumber() {
        when(emailLogRepository.countByIdempotencyKeyStartingWith(RESEND_PREFIX)).thenReturn(0L, 1L);
        when(emailLogRepository.saveAndFlush(any(EmailLog.class)))
                .thenThrow(violationOf("email_log_idempotency_key_key"))
                .thenAnswer(invocation -> invocation.getArgument(0));
        EmailLogView resentView = new EmailLogView(UUID.randomUUID(), Instant.now(), Instant.now(), RECIPIENT,
                "Subject", TEMPLATE, EmailStatus.SENT, null);
        when(emailService.send(eq(TEMPLATE), eq(RECIPIENT), anyString())).thenReturn(resentView);

        EmailLogView resent = sentEmailAdminService.resend(ORIGINAL_ID);

        assertThat(resent).isEqualTo(resentView);
        verify(emailService, times(1)).send(any(), any(), any());
        verify(emailService).send(TEMPLATE, RECIPIENT, "test:abc:resend:3");
        verify(adminAuditLog, times(1)).record(any(), any(), any(), any(), any());
        verify(adminAuditLog).record(eq("RESEND_EMAIL"), eq("EmailLog"), eq(resentView.id()), isNull(), any());
    }

    @Test
    void unknownTemplateFailsBeforeReservingAKey() {
        IllegalArgumentException unknownTemplate = new IllegalArgumentException("Unknown e-mail template: TEST");
        when(emailComposerRegistry.find(TEMPLATE)).thenThrow(unknownTemplate);

        assertThatThrownBy(() -> sentEmailAdminService.resend(ORIGINAL_ID)).isSameAs(unknownTemplate);

        verify(emailLogRepository, never()).saveAndFlush(any());
        verify(emailService, never()).send(any(), any(), any());
    }

    @Test
    void otherIntegrityViolationIsRethrown() {
        DataIntegrityViolationException violation = violationOf("email_log_provider_id_key");
        when(emailLogRepository.saveAndFlush(any(EmailLog.class))).thenThrow(violation);

        assertThatThrownBy(() -> sentEmailAdminService.resend(ORIGINAL_ID)).isSameAs(violation);

        verify(emailLogRepository, times(1)).saveAndFlush(any());
        verify(emailService, never()).send(any(), any(), any());
    }

    @Test
    void givesUpAfterFiveCollisions() {
        DataIntegrityViolationException violation = violationOf("email_log_idempotency_key_key");
        when(emailLogRepository.saveAndFlush(any(EmailLog.class))).thenThrow(violation);

        assertThatThrownBy(() -> sentEmailAdminService.resend(ORIGINAL_ID)).isSameAs(violation);

        verify(emailLogRepository, times(5)).saveAndFlush(any());
        verify(emailService, never()).send(any(), any(), any());
    }
}
