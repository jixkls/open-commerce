package org.opencommerce.notification.service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.notification.EmailService;
import org.opencommerce.notification.dto.EmailLogPage;
import org.opencommerce.notification.dto.EmailLogView;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.helper.ResendKeys;
import org.opencommerce.notification.mapper.EmailLogMapper;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.shared.persistence.ConstraintViolationHelper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Admin operations over the e-mail log. Resending and testing are not transactional on purpose:
 * {@link EmailService} commits each log write on its own and calls the provider outside of a transaction.
 * The audit entry is therefore written after the send, in a short transaction of its own.
 */
@Service
public class SentEmailAdminService {

    static final String EMAIL_LOG_ENTITY = "EmailLog";
    static final String RESEND_EMAIL = "RESEND_EMAIL";
    static final String SEND_TEST_EMAIL = "SEND_TEST_EMAIL";

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_RESEND_KEY_ATTEMPTS = 5;
    private static final String IDEMPOTENCY_KEY_CONSTRAINT = "email_log_idempotency_key_key";

    private final EmailLogRepository emailLogRepository;
    private final EmailLogMapper emailLogMapper;
    private final EmailService emailService;
    private final EmailComposerRegistry emailComposerRegistry;
    private final AdminAuditLog adminAuditLog;
    private final TransactionTemplate transactionTemplate;

    public SentEmailAdminService(EmailLogRepository emailLogRepository, EmailLogMapper emailLogMapper,
            EmailService emailService, EmailComposerRegistry emailComposerRegistry, AdminAuditLog adminAuditLog,
            PlatformTransactionManager transactionManager) {
        this.emailLogRepository = emailLogRepository;
        this.emailLogMapper = emailLogMapper;
        this.emailService = emailService;
        this.emailComposerRegistry = emailComposerRegistry;
        this.adminAuditLog = adminAuditLog;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public EmailLogPage list(EmailStatus status, String recipient, int page, int size) {
        int clampedPage = Math.max(page, 0);
        int clampedSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String recipientContains = recipient == null || recipient.isBlank() ? null : recipient.trim();
        Page<EmailLog> emailLogs = emailLogRepository.search(status, recipientContains,
                PageRequest.of(clampedPage, clampedSize));
        return new EmailLogPage(emailLogs.map(emailLogMapper::toView).getContent(), clampedPage, clampedSize,
                emailLogs.getTotalElements());
    }

    public EmailLogView resend(UUID emailLogId) {
        EmailLog original = emailLogRepository.findById(emailLogId)
                .orElseThrow(() -> new NotFoundException("email-log-not-found",
                        "E-mail log not found: " + emailLogId));
        emailComposerRegistry.find(original.getTemplate());
        String resendKey = reserveResendKey(original);
        EmailLogView resent = sendRecordingFailure(original.getTemplate(), original.getRecipient(), resendKey);
        audit(RESEND_EMAIL, resent, Map.of("resendOf", emailLogId.toString()));
        return resent;
    }

    public EmailLogView sendTest(String recipient) {
        EmailLogView sent = sendRecordingFailure(TestEmailComposer.TEMPLATE, recipient.strip(),
                "test:" + UUID.randomUUID());
        audit(SEND_TEST_EMAIL, sent, Map.of());
        return sent;
    }

    // Each request reserves its own key first, so a concurrent resend takes the next number instead of sharing a row.
    private String reserveResendKey(EmailLog original) {
        String baseKey = ResendKeys.baseKeyOf(original.getIdempotencyKey());
        for (int attempt = 1; ; attempt++) {
            long existingResendCount = transactionTemplate.execute(status -> emailLogRepository
                    .countByIdempotencyKeyStartingWith(ResendKeys.resendKeyPrefix(baseKey)));
            String resendKey = ResendKeys.resendKey(baseKey, existingResendCount);
            try {
                transactionTemplate.executeWithoutResult(status -> emailLogRepository.saveAndFlush(
                        new EmailLog(original.getRecipient(), original.getTemplate(), resendKey)));
                return resendKey;
            } catch (DataIntegrityViolationException exception) {
                if (attempt >= MAX_RESEND_KEY_ATTEMPTS
                        || !ConstraintViolationHelper.hasConstraintViolation(exception, IDEMPOTENCY_KEY_CONSTRAINT)) {
                    throw exception;
                }
            }
        }
    }

    /** The error message is left out: audit_log is append-only and provider errors may carry sensitive data. */
    private void audit(String action, EmailLogView emailLog, Map<String, String> details) {
        Map<String, String> after = new HashMap<>(details);
        after.put("template", emailLog.template());
        after.put("recipient", emailLog.recipient());
        after.put("status", emailLog.status().name());
        transactionTemplate.executeWithoutResult(
                status -> adminAuditLog.record(action, EMAIL_LOG_ENTITY, emailLog.id(), null, after));
    }

    /** A retryable failure is already stored as FAILED; return that record instead of an error. */
    private EmailLogView sendRecordingFailure(String template, String recipient, String idempotencyKey) {
        try {
            return emailService.send(template, recipient, idempotencyKey);
        } catch (EmailDeliveryException exception) {
            return emailLogRepository.findByIdempotencyKey(idempotencyKey).map(emailLogMapper::toView)
                    .orElseThrow(() -> exception);
        }
    }
}
