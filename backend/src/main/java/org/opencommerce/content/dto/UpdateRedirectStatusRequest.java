package org.opencommerce.content.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateRedirectStatusRequest(@NotNull Boolean active) {
}
