package org.opencommerce.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.opencommerce.notification.EmailComposer;
import org.opencommerce.notification.config.EmailProperties;
import org.opencommerce.notification.dto.ComposedEmail;
import org.opencommerce.notification.dto.EmailContext;
import org.opencommerce.notification.dto.EmailLogView;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.EmailSender;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.opencommerce.notification.mapper.EmailLogMapperImpl;
import org.opencommerce.notification.repository.EmailLogRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;

class DefaultEmailServiceTest {

    private static final String TEMPLATE = "TEST";
    private static final String RECIPIENT = "customer@example.com";
    private static final String KEY = "key-1";

    private EmailLogRepository emailLogRepository;
    private EmailSender emailSender;
    private EmailComposer emailComposer;
    private DefaultEmailService defaultEmailService;

    /** Runs the callback directly, without a real transaction. */
    private static final class DirectTransactionTemplate extends TransactionTemplate {

        @Override
        public <T> T execute(TransactionCallback<T> action) {
            return action.doInTransaction(mock(TransactionStatus.class));
        }
    }

    @BeforeEach
    void setUp() {
        emailLogRepository = mock(EmailLogRepository.class);
        emailSender = mock(EmailSender.class);
        emailComposer = mock(EmailComposer.class);
        when(emailComposer.template()).thenReturn(TEMPLATE);
        when(emailComposer.compose(any(EmailContext.class))).thenReturn(new ComposedEmail("Subject", "<p>Hi</p>"));
        when(emailLogRepository.save(any(EmailLog.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(emailLogRepository.saveAndFlush(any(EmailLog.class))).thenAnswer(invocation -> invocation.getArgument(0));
        defaultEmailService = newService("Store <no-reply@example.com>");
    }

    private DefaultEmailService newService(String from) {
        return new DefaultEmailService(
                emailLogRepository,
                new EmailComposerRegistry(List.of(emailComposer)),
                emailSender,
                new EmailLogMapperImpl(),
                new EmailProperties("smtp", from, new EmailProperties.Resend("https://api.resend.com", "", "")),
                new DirectTransactionTemplate());
    }

    private EmailLog emailLogWithStatus(EmailStatus status) {
        EmailLog emailLog = new EmailLog(RECIPIENT, TEMPLATE, KEY);
        if (status == EmailStatus.SENT) {
            emailLog.markSent("provider-1");
        } else if (status == EmailStatus.FAILED) {
            emailLog.markFailed("earlier failure");
        }
        return emailLog;
    }

    @Test
    void sendsNewEmailAndMarksSent() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(emailSender.send(any(OutgoingEmail.class))).thenReturn("provider-1");

        EmailLogView emailLogView = defaultEmailService.send(TEMPLATE, RECIPIENT, KEY);

        assertThat(emailLogView.status()).isEqualTo(EmailStatus.SENT);
        assertThat(emailLogView.subject()).isEqualTo("Subject");
        assertThat(emailLogView.recipient()).isEqualTo(RECIPIENT);
        ArgumentCaptor<OutgoingEmail> outgoingEmail = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(emailSender).send(outgoingEmail.capture());
        assertThat(outgoingEmail.getValue()).isEqualTo(
                new OutgoingEmail("Store <no-reply@example.com>", RECIPIENT, "Subject", "<p>Hi</p>", KEY));
    }

    @Test
    void alreadySentKeyIsNotSentAgain() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(emailLogWithStatus(EmailStatus.SENT)));

        EmailLogView emailLogView = defaultEmailService.send(TEMPLATE, RECIPIENT, KEY);

        assertThat(emailLogView.status()).isEqualTo(EmailStatus.SENT);
        verify(emailSender, never()).send(any());
    }

    @Test
    void queuedKeyIsSentAgain() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(emailLogWithStatus(EmailStatus.QUEUED)));
        when(emailSender.send(any(OutgoingEmail.class))).thenReturn(null);

        EmailLogView emailLogView = defaultEmailService.send(TEMPLATE, RECIPIENT, KEY);

        assertThat(emailLogView.status()).isEqualTo(EmailStatus.SENT);
        verify(emailSender).send(any());
    }

    @Test
    void failedKeyIsRetriedWithSameKey() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(emailLogWithStatus(EmailStatus.FAILED)));
        when(emailSender.send(any(OutgoingEmail.class))).thenReturn("provider-2");

        EmailLogView emailLogView = defaultEmailService.send(TEMPLATE, RECIPIENT, KEY);

        assertThat(emailLogView.status()).isEqualTo(EmailStatus.SENT);
        assertThat(emailLogView.errorMessage()).isNull();
        ArgumentCaptor<OutgoingEmail> outgoingEmail = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(emailSender).send(outgoingEmail.capture());
        assertThat(outgoingEmail.getValue().idempotencyKey()).isEqualTo(KEY);
        verify(emailLogRepository, never()).saveAndFlush(any());
    }

    @Test
    void retryableFailureMarksFailedAndRethrows() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        EmailDeliveryException failure = new EmailDeliveryException("provider down", true, null);
        when(emailSender.send(any(OutgoingEmail.class))).thenThrow(failure);

        assertThatThrownBy(() -> defaultEmailService.send(TEMPLATE, RECIPIENT, KEY)).isSameAs(failure);

        ArgumentCaptor<EmailLog> saved = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository, times(2)).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(saved.getValue().getErrorMessage()).isEqualTo("provider down");
    }

    @Test
    void permanentFailureMarksFailedWithoutThrowing() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(emailSender.send(any(OutgoingEmail.class)))
                .thenThrow(new EmailDeliveryException("invalid address", false, null));

        EmailLogView emailLogView = defaultEmailService.send(TEMPLATE, RECIPIENT, KEY);

        assertThat(emailLogView.status()).isEqualTo(EmailStatus.FAILED);
        assertThat(emailLogView.errorMessage()).isEqualTo("invalid address");
    }

    @Test
    void composeFailureMarksFailedAndRethrowsRetryable() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(emailComposer.compose(any(EmailContext.class))).thenThrow(new IllegalStateException("order not found"));

        assertThatThrownBy(() -> defaultEmailService.send(TEMPLATE, RECIPIENT, KEY))
                .isInstanceOfSatisfying(EmailDeliveryException.class, exception -> {
                    assertThat(exception.isRetryable()).isTrue();
                    assertThat(exception.getMessage()).startsWith("Failed to compose e-mail: ");
                });

        ArgumentCaptor<EmailLog> saved = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(saved.getValue().getSubject()).isNull();
        assertThat(saved.getValue().getErrorMessage()).startsWith("Failed to compose e-mail: ");
        verify(emailSender, never()).send(any());
    }

    @Test
    void concurrentSendsWithSameKeyKeepOneRecord() {
        EmailLog winnerRecord = emailLogWithStatus(EmailStatus.QUEUED);
        when(emailLogRepository.findByIdempotencyKey(KEY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winnerRecord));
        when(emailLogRepository.saveAndFlush(any(EmailLog.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));
        when(emailSender.send(any(OutgoingEmail.class))).thenReturn(null);

        EmailLogView emailLogView = defaultEmailService.send(TEMPLATE, RECIPIENT, KEY);

        assertThat(emailLogView.status()).isEqualTo(EmailStatus.SENT);
        verify(emailLogRepository, times(1)).saveAndFlush(any());
        verify(emailSender).send(any());
    }

    @Test
    void unexpectedSenderFailureMarksFailedAndRethrowsRetryable() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(emailSender.send(any(OutgoingEmail.class))).thenThrow(new RestClientException("socket closed"));

        assertThatThrownBy(() -> defaultEmailService.send(TEMPLATE, RECIPIENT, KEY))
                .isInstanceOfSatisfying(EmailDeliveryException.class, exception -> {
                    assertThat(exception.isRetryable()).isTrue();
                    assertThat(exception.getMessage()).isEqualTo("E-mail delivery failed: socket closed");
                    assertThat(exception.getCause()).isInstanceOf(RestClientException.class);
                });

        ArgumentCaptor<EmailLog> saved = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository, times(2)).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(saved.getValue().getErrorMessage()).isEqualTo("E-mail delivery failed: socket closed");
    }

    @Test
    void lockFailureOnSubjectSaveNeverCallsTheProvider() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(emailLogRepository.save(any(EmailLog.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(EmailLog.class, "id"));

        assertThatThrownBy(() -> defaultEmailService.send(TEMPLATE, RECIPIENT, KEY))
                .isInstanceOfSatisfying(EmailDeliveryException.class, exception -> {
                    assertThat(exception.isRetryable()).isTrue();
                    assertThat(exception.getMessage())
                            .isEqualTo("Another send with the same idempotency key is in progress");
                });

        verify(emailSender, never()).send(any());
    }

    @Test
    void lockFailureAfterAcceptedSendDoesNotMarkFailed() {
        when(emailLogRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(emailSender.send(any(OutgoingEmail.class))).thenReturn("provider-1");
        when(emailLogRepository.save(any(EmailLog.class)))
                .thenAnswer(invocation -> invocation.getArgument(0))
                .thenThrow(new ObjectOptimisticLockingFailureException(EmailLog.class, "id"));

        assertThatThrownBy(() -> defaultEmailService.send(TEMPLATE, RECIPIENT, KEY))
                .isInstanceOf(EmailDeliveryException.class);

        ArgumentCaptor<EmailLog> saved = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).noneMatch(emailLog -> emailLog.getStatus() == EmailStatus.FAILED);
        verify(emailSender, times(1)).send(any());
    }

    @Test
    void blankFromFailsFast() {
        assertThatThrownBy(() -> newService(" "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Missing required property: opencommerce.email.from");
    }
}
