package org.opencommerce.shared.webhook;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WebhookReceiptService {

    private final WebhookReceiptRepository webhookReceiptRepository;

    public WebhookReceiptService(WebhookReceiptRepository webhookReceiptRepository) {
        this.webhookReceiptRepository = webhookReceiptRepository;
    }

    /**
     * Records the delivery and returns true when the key is new; returns false when it was already received.
     */
    @Transactional
    public boolean registerFirstTime(WebhookProvider provider, String dedupKey) {
        WebhookReceiptId webhookReceiptId = new WebhookReceiptId(provider, dedupKey);
        if (webhookReceiptRepository.existsById(webhookReceiptId)) {
            return false;
        }
        webhookReceiptRepository.save(new WebhookReceipt(provider, dedupKey));
        return true;
    }
}
