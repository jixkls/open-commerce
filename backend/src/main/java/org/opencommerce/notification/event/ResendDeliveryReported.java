package org.opencommerce.notification.event;

public record ResendDeliveryReported(String providerEmailId, String type, String detail) {
}
