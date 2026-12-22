package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.shared.webhook.WebhookReceipt;
import org.opencommerce.shared.webhook.WebhookReceiptRepository;
import org.testfixture.base.SampleRecord;
import org.testfixture.base.SampleRecordRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/base")
@Import({TestcontainersConfiguration.class, BaseEntityIT.FixturePersistenceConfig.class})
class BaseEntityIT {

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = {AuditRevision.class, SampleRecord.class, WebhookReceipt.class})
    @EnableJpaRepositories(basePackageClasses = {SampleRecordRepository.class, WebhookReceiptRepository.class})
    static class FixturePersistenceConfig {
    }

    @Autowired
    SampleRecordRepository repository;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    EntityManager entityManager;

    @Autowired
    JdbcClient jdbc;

    @AfterEach
    void tearDown() {
        jdbc.sql("DELETE FROM sample_record_aud").update();
        jdbc.sql("DELETE FROM audit_revision").update();
        jdbc.sql("DELETE FROM sample_record").update();
    }

    @Test
    void assignsUuidV7TimestampsAndVersion() {
        SampleRecord created = transactions.execute(status -> repository.saveAndFlush(new SampleRecord("initial")));
        assertThat(created).isNotNull();
        assertThat(created.getId()).isNotNull();
        assertThat(created.getId().version()).isEqualTo(7);
        assertThat(created.getVersion()).isZero();
        assertThat(created.getCreatedAt()).isNotNull();
        assertThat(created.getUpdatedAt()).isNotNull();

        Instant firstUpdatedAt = created.getUpdatedAt();
        UUID id = created.getId();

        SampleRecord updated = transactions.execute(status -> {
            SampleRecord managed = repository.findById(id).orElseThrow();
            managed.setName("renamed");
            return repository.saveAndFlush(managed);
        });

        assertThat(updated).isNotNull();
        assertThat(updated.getVersion()).isEqualTo(1L);
        assertThat(updated.getCreatedAt()).isEqualTo(created.getCreatedAt());
        assertThat(updated.getUpdatedAt()).isAfterOrEqualTo(firstUpdatedAt);
    }

    @Test
    void recordsEnversRevisionWithActor() {
        UUID id = transactions.execute(status -> repository.saveAndFlush(new SampleRecord("v1")).getId());

        transactions.executeWithoutResult(status -> {
            SampleRecord managed = repository.findById(id).orElseThrow();
            managed.setName("v2");
            repository.saveAndFlush(managed);
        });

        transactions.executeWithoutResult(status -> {
            AuditReader reader = AuditReaderFactory.get(entityManager);
            List<Number> revisions = reader.getRevisions(SampleRecord.class, id);
            assertThat(revisions).hasSize(2);

            AuditRevision latest = reader.findRevision(AuditRevision.class, revisions.getLast());
            assertThat(latest.getChangedBy()).isEqualTo(SystemActorProvider.SYSTEM_ACTOR);
            assertThat(latest.getRevisionTimestamp()).isNotNull();
        });
    }

    @Test
    void concurrentUpdateThrowsOptimisticLockException() {
        UUID id = transactions.execute(status -> repository.saveAndFlush(new SampleRecord("v1")).getId());

        SampleRecord staleCopy = transactions.execute(status -> repository.findById(id).orElseThrow());

        transactions.executeWithoutResult(status -> {
            SampleRecord fresh = repository.findById(id).orElseThrow();
            fresh.setName("winner");
            repository.saveAndFlush(fresh);
        });

        staleCopy.setName("stale-writer");
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> repository.saveAndFlush(staleCopy)))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
