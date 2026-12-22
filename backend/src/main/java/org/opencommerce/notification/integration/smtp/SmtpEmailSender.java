package org.opencommerce.notification.integration.smtp;

import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.EmailSender;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

class SmtpEmailSender implements EmailSender {

    private final JavaMailSender javaMailSender;

    SmtpEmailSender(JavaMailSender javaMailSender) {
        this.javaMailSender = javaMailSender;
    }

    @Override
    public String send(OutgoingEmail email) {
        try {
            MimeMessage mimeMessage = javaMailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, StandardCharsets.UTF_8.name());
            helper.setFrom(email.from());
            helper.setTo(email.to());
            helper.setSubject(email.subject());
            helper.setText(email.html(), true);
            javaMailSender.send(mimeMessage);
            return null;
        } catch (MailException exception) {
            throw new EmailDeliveryException("SMTP delivery failed: " + exception.getMessage(),
                    !isPermanent(exception), exception);
        } catch (MessagingException exception) {
            throw new EmailDeliveryException("SMTP delivery failed: " + exception.getMessage(), false, exception);
        }
    }

    private static boolean isPermanent(MailException exception) {
        if (exception instanceof MailParseException || exception instanceof MailPreparationException) {
            return true;
        }
        return exception instanceof MailSendException && rootCause(exception) instanceof SendFailedException;
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }
}
