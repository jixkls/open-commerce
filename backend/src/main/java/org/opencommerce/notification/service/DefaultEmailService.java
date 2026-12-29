package org.opencommerce.notification.service;

import java.util.Set;
import java.util.function.Consumer;
import org.opencommerce.notification.EmailComposer;
import org.opencommerce.notification.EmailService;
import org.opencommerce.notification.config.EmailProperties;
import org.opencommerce.notification.dto.ComposedEmail;
import org.opencommerce.notification.dto.EmailContext;
import org.opencommerce.notification.dto.EmailLogView;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.EmailSender;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.opencommerce.notification.mapper.EmailLogMapper;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Not annotated with {@code @Transactional} on purpose: every log write commits in its own
 * transaction, and the provider call runs outside of any database transaction.
 */
@Service
class DefaultEmailService implements EmailService {

    private static final Set<EmailStatus> FINAL_STATUSES = Set.of(
            EmailStatus.SENT, EmailStatus.DELIVERED, EmailStatus.BOUNCED, EmailStatus.COMPLAINED);

    private final EmailLogRepository emailLogRepository;
    private final EmailComposerRegistry emailComposerRegistry;
    private final EmailSender emailSender;
    private final EmailLogMapper emailLogMapper;
    private final TransactionTemplate transactionTemplate;
    private final String from;

    @Autowired
    DefaultEmailService(
            EmailLogRepository emailLogRepository,
            EmailComposerRegistry emailComposerRegistry,
            EmailSender emailSender,
            EmailLogMapper emailLogMapper,
            EmailProperties emailProperties,
            PlatformTransactionManager transactionManager) {
        this(emailLogRepository, emailComposerRegistry, emailSender, emailLogMapper, emailProperties,
                newTransactionTemplate(transactionManager));
    }

    DefaultEmailService(
            EmailLogRepository emailLogRepository,
            EmailComposerRegistry emailComposerRegistry,
            EmailSender emailSender,
            EmailLogMapper emailLogMapper,
            EmailProperties emailProperties,
            TransactionTemplate transactionTemplate) {
        if (emailProperties.from() == null || emailProperties.from().isBlank()) {
            throw new IllegalStateException("Missing required property: opencommerce.email.from");
        }
        this.emailLogRepository = emailLogRepository;
        this.emailComposerRegistry = emailComposerRegistry;
        this.emailSender = emailSender;
        this.emailLogMapper = emailLogMapper;
        this.transactionTemplate = transactionTemplate;
        this.from = emailProperties.from();
    }

    private static TransactionTemplate newTransactionTemplate(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    @Override
    public EmailLogView send(String template, String recipient, String idempotencyKey) {
        EmailComposer composer = emailComposerRegistry.find(template);
        EmailLog emailLog = findOrCreate(template, recipient, idempotencyKey);
        if (FINAL_STATUSES.contains(emailLog.getStatus())) {
            return emailLogMapper.toView(emailLog);
        }

        ComposedEmail composedEmail;
        try {
            composedEmail = composer.compose(new EmailContext(emailLog.getRecipient()));
        } catch (RuntimeException exception) {
            String message = "Failed to compose e-mail: " + exception.getMessage();
            update(emailLog, loaded -> loaded.markFailed(message));
            throw new EmailDeliveryException(message, true, exception);
        }
        emailLog = update(emailLog, loaded -> loaded.defineSubject(composedEmail.subject()));

        String providerId;
        try {
            providerId = emailSender.send(new OutgoingEmail(
                    from, emailLog.getRecipient(), composedEmail.subject(), composedEmail.html(), idempotencyKey));
        } catch (EmailDeliveryException exception) {
            emailLog = update(emailLog, loaded -> loaded.markFailed(exception.getMessage()));
            if (exception.isRetryable()) {
                throw exception;
            }
            return emailLogMapper.toView(emailLog);
        } catch (RuntimeException exception) {
            String message = "E-mail delivery failed: " + exception.getMessage();
            update(emailLog, loaded -> loaded.markFailed(message));
            throw new EmailDeliveryException(message, true, exception);
        }
        // Outside the try/catch: a database failure after the provider accepted the e-mail must not become FAILED.
        emailLog = update(emailLog, loaded -> loaded.markSent(providerId));
        return emailLogMapper.toView(emailLog);
    }

    private EmailLog findOrCreate(String template, String recipient, String idempotencyKey) {
        EmailLog existing = transactionTemplate.execute(
                status -> emailLogRepository.findByIdempotencyKey(idempotencyKey).orElse(null));
        if (existing != null) {
            return existing;
        }
        try {
            return transactionTemplate.execute(
                    status -> emailLogRepository.saveAndFlush(new EmailLog(recipient, template, idempotencyKey)));
        } catch (DataIntegrityViolationException exception) {
            return transactionTemplate.execute(
                    status -> emailLogRepository.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> exception));
        }
    }

    private EmailLog update(EmailLog emailLog, Consumer<EmailLog> change) {
        change.accept(emailLog);
        try {
            return transactionTemplate.execute(status -> emailLogRepository.save(emailLog));
        } catch (OptimisticLockingFailureException exception) {
            throw new EmailDeliveryException(
                    "Another send with the same idempotency key is in progress", true, exception);
        }
    }
}
