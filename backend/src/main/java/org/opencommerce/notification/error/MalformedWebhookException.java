package org.opencommerce.notification.error;

public class MalformedWebhookException extends RuntimeException {

    public MalformedWebhookException(Throwable cause) {
        super("Malformed webhook payload", cause);
    }
}
