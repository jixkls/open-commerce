package org.opencommerce.shared.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Import(TestcontainersConfiguration.class)
class WebhookReceiptServiceIT {

    @Autowired
    WebhookReceiptService webhookReceiptService;

    @Autowired
    WebhookReceiptRepository webhookReceiptRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @AfterEach
    void tearDown() {
        webhookReceiptRepository.deleteAll();
    }

    @Test
    void registersFirstDeliveryOnly() {
        AtomicInteger actionRuns = new AtomicInteger();
        Runnable action = actionRuns::incrementAndGet;

        assertThat(webhookReceiptService.processFirstTime(WebhookProvider.RESEND, "evt-1", action)).isTrue();
        assertThat(webhookReceiptService.processFirstTime(WebhookProvider.RESEND, "evt-1", action)).isFalse();
        assertThat(webhookReceiptService.processFirstTime(WebhookProvider.MERCADO_PAGO, "evt-1", action)).isTrue();
        assertThat(actionRuns).hasValue(2);
    }

    @Test
    void concurrentDuplicateDeliveryRunsTheActionOnce() throws Exception {
        CountDownLatch inserted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger secondActionRuns = new AtomicInteger();
        ExecutorService executorService = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> firstDelivery = executorService.submit(() -> webhookReceiptService.processFirstTime(
                    WebhookProvider.RESEND, "race-1", () -> {
                        inserted.countDown();
                        await(release);
                    }));
            await(inserted);
            Future<Boolean> secondDelivery = executorService.submit(() -> webhookReceiptService.processFirstTime(
                    WebhookProvider.RESEND, "race-1", secondActionRuns::incrementAndGet));
            awaitBackendWaitingOnLock();
            release.countDown();

            assertThat(firstDelivery.get(10, TimeUnit.SECONDS)).isTrue();
            assertThat(secondDelivery.get(10, TimeUnit.SECONDS)).isFalse();
            assertThat(secondActionRuns).hasValue(0);
            assertThat(webhookReceiptRepository.count()).isEqualTo(1);
        } finally {
            release.countDown();
            executorService.shutdown();
        }
    }

    @Test
    void actionFailureRollsBackTheReceipt() {
        RuntimeException failure = new IllegalStateException("action failed");
        AtomicInteger actionRuns = new AtomicInteger();

        assertThatThrownBy(() -> webhookReceiptService.processFirstTime(WebhookProvider.RESEND, "evt-failure", () -> {
            throw failure;
        })).isSameAs(failure);

        assertThat(webhookReceiptRepository.count()).isZero();
        assertThat(webhookReceiptService.processFirstTime(WebhookProvider.RESEND, "evt-failure",
                actionRuns::incrementAndGet)).isTrue();
        assertThat(actionRuns).hasValue(1);
    }

    private void awaitBackendWaitingOnLock() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        CountDownLatch pollInterval = new CountDownLatch(1);
        while (System.nanoTime() < deadline) {
            Integer waitingBackends = jdbcTemplate.queryForObject(
                    "select count(*) from pg_stat_activity "
                            + "where datname = current_database() and wait_event_type = 'Lock'",
                    Integer.class);
            if (waitingBackends != null && waitingBackends > 0) {
                return;
            }
            try {
                pollInterval.await(50, TimeUnit.MILLISECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(exception);
            }
        }
        throw new AssertionError("No database backend waited on a lock within 10 seconds");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                throw new AssertionError("Latch was not released in time");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }
}
