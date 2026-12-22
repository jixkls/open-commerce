package org.opencommerce.notification.integration;

public record OutgoingEmail(String from, String to, String subject, String html, String idempotencyKey) {
}
