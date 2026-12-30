package org.opencommerce.content.service;

import java.util.UUID;
import java.util.concurrent.Executor;
import org.opencommerce.content.repository.Redirect301Repository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RedirectHitRecorder {

    private static final Logger log = LoggerFactory.getLogger(RedirectHitRecorder.class);

    private final Executor executor;
    private final Redirect301Repository repository;
    private final TransactionTemplate transactionTemplate;

    public RedirectHitRecorder(@Qualifier("redirectHitExecutor") Executor executor,
            Redirect301Repository repository,
            TransactionTemplate transactionTemplate) {
        this.executor = executor;
        this.repository = repository;
        this.transactionTemplate = transactionTemplate;
    }

    public void recordHitAsync(UUID id) {
        executor.execute(() -> {
            try {
                transactionTemplate.executeWithoutResult(status -> repository.incrementHitCountIfActive(id));
            } catch (RuntimeException ex) {
                log.warn("Failed to increment redirect hit count for {}", id, ex);
            }
        });
    }
}
