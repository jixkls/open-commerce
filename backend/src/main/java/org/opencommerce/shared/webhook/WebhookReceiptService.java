package org.opencommerce.shared.webhook;

import org.opencommerce.shared.persistence.ConstraintViolationHelper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WebhookReceiptService {

    private final WebhookReceiptRepository webhookReceiptRepository;
    private final TransactionTemplate transactionTemplate;

    public WebhookReceiptService(WebhookReceiptRepository webhookReceiptRepository,
            PlatformTransactionManager transactionManager) {
        this.webhookReceiptRepository = webhookReceiptRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Records the delivery and runs the action in the same new transaction, once per key; returns false without
     * running the action when the key was already received, including when a concurrent delivery records it first.
     */
    public boolean processFirstTime(WebhookProvider provider, String dedupKey, Runnable action) {
        try {
            return transactionTemplate.execute(status -> {
                if (webhookReceiptRepository.existsById(new WebhookReceiptId(provider, dedupKey))) {
                    return false;
                }
                webhookReceiptRepository.saveAndFlush(new WebhookReceipt(provider, dedupKey));
                action.run();
                return true;
            });
        } catch (DataIntegrityViolationException exception) {
            if (ConstraintViolationHelper.hasConstraintViolation(exception, "webhook_receipt_pkey")) {
                return false;
            }
            throw exception;
        }
    }
}
