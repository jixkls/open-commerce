package org.opencommerce.shared.webhook;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.io.Serializable;

@Embeddable
public record WebhookReceiptId(
        @Enumerated(EnumType.STRING) @Column(name = "provider", nullable = false, length = 30) WebhookProvider provider,
        @Column(name = "dedup_key", nullable = false, length = 255) String dedupKey)
        implements Serializable {
}
