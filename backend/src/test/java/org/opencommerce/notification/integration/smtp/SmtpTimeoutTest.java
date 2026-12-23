package org.opencommerce.notification.integration.smtp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.opencommerce.notification.error.EmailDeliveryException;
import org.opencommerce.notification.integration.OutgoingEmail;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Regression: a server that accepts the connection but never answers must not block the sender forever. */
class SmtpTimeoutTest {

    @Test
    void silentServerFailsWithRetryableErrorInsteadOfHanging() throws Exception {
        try (ServerSocket silentServer = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread acceptor = Thread.ofVirtual().start(() -> {
                try (Socket ignored = silentServer.accept()) {
                    Thread.sleep(Duration.ofSeconds(15));
                } catch (Exception ignored) {
                    // server closed by the test
                }
            });
            JavaMailSenderImpl javaMailSender = new JavaMailSenderImpl();
            javaMailSender.setHost(InetAddress.getLoopbackAddress().getHostAddress());
            javaMailSender.setPort(silentServer.getLocalPort());
            Properties properties = new Properties();
            properties.put("mail.smtp.connectiontimeout", "500");
            properties.put("mail.smtp.timeout", "500");
            properties.put("mail.smtp.writetimeout", "500");
            javaMailSender.setJavaMailProperties(properties);
            SmtpEmailSender smtpEmailSender = new SmtpEmailSender(javaMailSender);

            EmailDeliveryException exception = assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                    catchThrowableOfType(EmailDeliveryException.class, () -> smtpEmailSender.send(new OutgoingEmail(
                            "Store <no-reply@example.com>", "customer@example.com", "Subject", "<p>Hi</p>", "key-1"))));

            assertThat(exception).isNotNull();
            assertThat(exception.isRetryable()).isTrue();
            acceptor.interrupt();
        }
    }
}
