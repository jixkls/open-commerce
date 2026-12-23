package org.opencommerce.notification.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record TestEmailRequest(@NotBlank @Email String recipient) {

    /** Surrounding spaces are ignored, so a pasted address with padding is still valid. */
    public TestEmailRequest {
        recipient = recipient == null ? null : recipient.strip();
    }
}
