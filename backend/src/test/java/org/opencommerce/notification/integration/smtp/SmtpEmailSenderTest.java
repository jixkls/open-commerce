package org.opencommerce.notification.integration.smtp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.mail.SendFailedException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class SmtpEmailSenderTest {

    private final OutgoingEmail outgoingEmail =
            new OutgoingEmail("Store <no-reply@example.com>", "customer@example.com", "Subject", "<p>Hi</p>", "key-1");

    private JavaMailSender javaMailSender;
    private SmtpEmailSender smtpEmailSender;

    @BeforeEach
    void setUp() {
        javaMailSender = mock(JavaMailSender.class);
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        smtpEmailSender = new SmtpEmailSender(javaMailSender);
    }

    @Test
    void successReturnsNoProviderId() {
        assertThat(smtpEmailSender.send(outgoingEmail)).isNull();
    }

    @Test
    void parseErrorIsPermanent() {
        doThrow(new MailParseException("bad address")).when(javaMailSender).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));

        EmailDeliveryException exception = catchThrowableOfType(
                EmailDeliveryException.class, () -> smtpEmailSender.send(outgoingEmail));

        assertThat(exception.isRetryable()).isFalse();
    }

    @Test
    void sendFailedExceptionIsPermanent() {
        doThrow(new MailSendException("rejected", new SendFailedException("invalid address")))
                .when(javaMailSender).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));

        EmailDeliveryException exception = catchThrowableOfType(
                EmailDeliveryException.class, () -> smtpEmailSender.send(outgoingEmail));

        assertThat(exception.isRetryable()).isFalse();
    }

    @Test
    void connectionErrorIsRetryable() {
        doThrow(new MailSendException("connection refused", new java.net.ConnectException("refused")))
                .when(javaMailSender).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));

        EmailDeliveryException exception = catchThrowableOfType(
                EmailDeliveryException.class, () -> smtpEmailSender.send(outgoingEmail));

        assertThat(exception.isRetryable()).isTrue();
    }
}
