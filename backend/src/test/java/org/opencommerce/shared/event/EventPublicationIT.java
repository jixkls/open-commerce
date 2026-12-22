package org.opencommerce.shared.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = {
                "opencommerce.events.resubmission.fixed-delay=200ms",
                "opencommerce.events.resubmission.failed-min-age=0s"
        })
@Import({TestcontainersConfiguration.class, EventPublicationIT.ListenerConfig.class})
class EventPublicationIT {

    public record SampleDomainEvent(UUID id, boolean failFirstAttempt, long delayMillis) {

        public SampleDomainEvent(UUID id, boolean failFirstAttempt) {
            this(id, failFirstAttempt, 0L);
        }
    }

    static class SampleEventListener {

        private final ConcurrentHashMap<UUID, AtomicInteger> attempts = new ConcurrentHashMap<>();
        private final ConcurrentHashMap<UUID, AtomicInteger> active = new ConcurrentHashMap<>();
        private final ConcurrentHashMap<UUID, AtomicInteger> maxConcurrent = new ConcurrentHashMap<>();

        @ApplicationModuleListener
        void on(SampleDomainEvent event) throws InterruptedException {
            int inFlight = active.computeIfAbsent(event.id(), ignored -> new AtomicInteger()).incrementAndGet();
            maxConcurrent.computeIfAbsent(event.id(), ignored -> new AtomicInteger())
                    .accumulateAndGet(inFlight, Math::max);
            try {
                int attempt = attempts.computeIfAbsent(event.id(), ignored -> new AtomicInteger()).incrementAndGet();
                if (event.delayMillis() > 0L) {
                    Thread.sleep(event.delayMillis());
                }
                if (event.failFirstAttempt() && attempt == 1) {
                    throw new IllegalStateException("Simulated transient listener failure");
                }
            } finally {
                active.get(event.id()).decrementAndGet();
            }
        }

        int attemptsFor(UUID id) {
            AtomicInteger counter = attempts.get(id);
            return counter == null ? 0 : counter.get();
        }

        int maxConcurrentFor(UUID id) {
            AtomicInteger counter = maxConcurrent.get(id);
            return counter == null ? 0 : counter.get();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ListenerConfig {

        @Bean
        SampleEventListener sampleEventListener() {
            return new SampleEventListener();
        }
    }

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    CompletedEventPublications completedEventPublications;

    @Autowired
    SampleEventListener listener;

    @Test
    void completesPublicationAfterCommit() {
        UUID eventId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> events.publishEvent(new SampleDomainEvent(eventId, false)));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(listener.attemptsFor(eventId)).isEqualTo(1);
            assertThat(completedEventPublications.findAll())
                    .anyMatch(pub -> pub.getEvent() instanceof SampleDomainEvent e && e.id().equals(eventId));
        });
    }

    @Test
    void failedListenerIsResubmitted() {
        UUID eventId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> events.publishEvent(new SampleDomainEvent(eventId, true)));

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(listener.attemptsFor(eventId)).isEqualTo(2);
            assertThat(completedEventPublications.findAll())
                    .anyMatch(pub -> pub.getEvent() instanceof SampleDomainEvent e && e.id().equals(eventId));
        });

        await().during(Duration.ofMillis(700)).atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                assertThat(listener.attemptsFor(eventId)).isEqualTo(2));
    }

    @Test
    void slowListenerIsNotResubmittedWhileProcessing() {
        UUID eventId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> events.publishEvent(new SampleDomainEvent(eventId, false, 700L)));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(listener.attemptsFor(eventId)).isEqualTo(1);
            assertThat(listener.maxConcurrentFor(eventId)).isEqualTo(1);
            assertThat(completedEventPublications.findAll())
                    .anyMatch(pub -> pub.getEvent() instanceof SampleDomainEvent e && e.id().equals(eventId));
        });

        await().during(Duration.ofMillis(700)).atMost(Duration.ofSeconds(2)).untilAsserted(() -> {
            assertThat(listener.attemptsFor(eventId)).isEqualTo(1);
            assertThat(listener.maxConcurrentFor(eventId)).isEqualTo(1);
        });
    }
}
