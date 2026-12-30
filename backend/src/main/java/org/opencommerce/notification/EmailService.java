package org.opencommerce.notification;

import org.opencommerce.notification.dto.EmailLogView;

/**
 * Sends a transactional e-mail and records it in the e-mail log. Calling it again with the same
 * idempotency key never sends the same e-mail twice once it has been sent. Two calls with the same key
 * running at the same time may both send with SMTP (the Resend provider dedups through the
 * Idempotency-Key header), so callers must not send the same key concurrently.
 */
public interface EmailService {

    EmailLogView send(String template, String recipient, String idempotencyKey);
}
