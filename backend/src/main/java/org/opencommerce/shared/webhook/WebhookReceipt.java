package org.opencommerce.shared.webhook;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "webhook_receipt")
public class WebhookReceipt {

    @EmbeddedId
    private WebhookReceiptId id;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected WebhookReceipt() {
    }

    public WebhookReceipt(WebhookProvider provider, String dedupKey) {
        this.id = new WebhookReceiptId(provider, dedupKey);
        this.receivedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public WebhookReceiptId getId() {
        return id;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }
}
