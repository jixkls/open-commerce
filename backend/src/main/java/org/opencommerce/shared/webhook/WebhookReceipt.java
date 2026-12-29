package org.opencommerce.shared.webhook;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "webhook_receipt")
public class WebhookReceipt implements Persistable<WebhookReceiptId> {

    @EmbeddedId
    private WebhookReceiptId id;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Transient
    private boolean newReceipt = true;

    protected WebhookReceipt() {
    }

    public WebhookReceipt(WebhookProvider provider, String dedupKey) {
        this.id = new WebhookReceiptId(provider, dedupKey);
        this.receivedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    @Override
    public WebhookReceiptId getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return newReceipt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        newReceipt = false;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }
}
