package org.opencommerce.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.helper.EmailStatusTransitions;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Table(name = "email_log")
public class EmailLog extends BaseEntity {

    @Column(name = "recipient", nullable = false, length = 320)
    private String recipient;

    @Column(name = "subject", length = 998)
    private String subject;

    @Column(name = "template", nullable = false, length = 100)
    private String template;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private EmailStatus status;

    @Column(name = "provider_id")
    private String providerId;

    @Column(name = "idempotency_key", nullable = false, length = 256)
    private String idempotencyKey;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    protected EmailLog() {
    }

    public EmailLog(String recipient, String template, String idempotencyKey) {
        this.recipient = recipient;
        this.template = template;
        this.idempotencyKey = idempotencyKey;
        this.status = EmailStatus.QUEUED;
    }

    public void defineSubject(String subject) {
        this.subject = subject;
    }

    public void markSent(String providerId) {
        this.providerId = providerId;
        this.status = EmailStatus.SENT;
        this.errorMessage = null;
    }

    public void markFailed(String errorMessage) {
        this.status = EmailStatus.FAILED;
        this.errorMessage = errorMessage;
    }

    /**
     * Applies a status reported by the provider only when it moves forward; returns whether it changed.
     */
    public boolean applyProviderStatus(EmailStatus newStatus, String errorMessage) {
        if (!EmailStatusTransitions.canMove(status, newStatus)) {
            return false;
        }
        this.status = newStatus;
        if (errorMessage != null) {
            this.errorMessage = errorMessage;
        }
        return true;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getSubject() {
        return subject;
    }

    public String getTemplate() {
        return template;
    }

    public EmailStatus getStatus() {
        return status;
    }

    public String getProviderId() {
        return providerId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
