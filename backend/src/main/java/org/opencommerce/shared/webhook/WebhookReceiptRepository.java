package org.opencommerce.shared.webhook;

import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookReceiptRepository extends JpaRepository<WebhookReceipt, WebhookReceiptId> {
}
