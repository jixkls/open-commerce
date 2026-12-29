package org.opencommerce.notification.integration;

import org.opencommerce.notification.error.EmailDeliveryException;

public interface EmailSender {

    /**
     * Delivers the e-mail to the provider.
     *
     * @return the provider id of the sent e-mail, or {@code null} when the provider has none (SMTP)
     * @throws EmailDeliveryException when the provider rejects or fails to accept the e-mail
     */
    String send(OutgoingEmail email);
}
