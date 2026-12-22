package org.opencommerce.shared.crypto;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "opencommerce.security")
public record EncryptionProperties(@NotBlank String encryptionKey) {
}
