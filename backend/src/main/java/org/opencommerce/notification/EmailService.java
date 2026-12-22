package org.opencommerce.notification;

import org.opencommerce.notification.dto.EmailLogView;

/**
 * Sends a transactional e-mail and records it in the e-mail log. Calling it again with the same
 * idempotency key never sends the same e-mail twice once it has been sent.
 */
public interface EmailService {

    EmailLogView send(String template, String recipient, String idempotencyKey);
}
