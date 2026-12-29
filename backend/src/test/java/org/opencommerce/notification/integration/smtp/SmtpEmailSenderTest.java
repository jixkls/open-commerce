package org.opencommerce.notification.integration.smtp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.mail.Address;
import jakarta.mail.SendFailedException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.Map;
import java.util.Properties;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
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
    void rejectedRecipientIsPermanent() throws Exception {
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        Address[] invalidAddresses = {new InternetAddress("x@example.com")};
        SendFailedException rejection = new SendFailedException("Invalid Addresses", null, null, null, invalidAddresses);
        doThrow(new MailSendException(Map.of(mimeMessage, rejection)))
                .when(javaMailSender).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));

        EmailDeliveryException exception = catchThrowableOfType(
                EmailDeliveryException.class, () -> smtpEmailSender.send(outgoingEmail));

        assertThat(exception.isRetryable()).isFalse();
    }

    @Test
    void temporarilyUnsentRecipientIsRetryable() throws Exception {
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        Address[] validUnsentAddresses = {new InternetAddress("x@example.com")};
        SendFailedException temporaryFailure =
                new SendFailedException("Mailbox busy", null, null, validUnsentAddresses, null);
        doThrow(new MailSendException(Map.of(mimeMessage, temporaryFailure)))
                .when(javaMailSender).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));

        EmailDeliveryException exception = catchThrowableOfType(
                EmailDeliveryException.class, () -> smtpEmailSender.send(outgoingEmail));

        assertThat(exception.isRetryable()).isTrue();
    }

    @Test
    void smtpPermanentReplyCodeIsPermanent() {
        EmailDeliveryException exception = sendFailingWithSmtpReplyCode(554);

        assertThat(exception.isRetryable()).isFalse();
    }

    @Test
    void smtpTemporaryReplyCodeIsRetryable() {
        EmailDeliveryException exception = sendFailingWithSmtpReplyCode(451);

        assertThat(exception.isRetryable()).isTrue();
    }

    private EmailDeliveryException sendFailingWithSmtpReplyCode(int replyCode) {
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        SMTPSendFailedException smtpFailure = new SMTPSendFailedException(
                "RCPT TO:<x@example.com>", replyCode, "reply " + replyCode, null, null, null, null);
        doThrow(new MailSendException(Map.of(mimeMessage, smtpFailure)))
                .when(javaMailSender).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));

        return catchThrowableOfType(EmailDeliveryException.class, () -> smtpEmailSender.send(outgoingEmail));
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
