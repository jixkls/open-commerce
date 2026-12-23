package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.opencommerce.OpenCommerceApplication;
import org.opencommerce.TestcontainersConfiguration;
import org.testfixture.base.SampleRecord;
import org.testfixture.base.SampleRecordRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/base")
@Import({TestcontainersConfiguration.class, BaseEntityIT.FixturePersistenceConfig.class})
class BaseEntityIT {

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = {OpenCommerceApplication.class, SampleRecord.class})
    @EnableJpaRepositories(basePackageClasses = {OpenCommerceApplication.class, SampleRecordRepository.class})
    static class FixturePersistenceConfig {
    }

    @Autowired
    SampleRecordRepository repository;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    EntityManager entityManager;

    @Autowired
    EntityHistoryReader historyReader;

    // No cleanup: audit_revision and sample_record_aud are append-only, so each test works on its own ids.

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
    void historyReaderListsRevisionsNewestFirstWithChangedFields() {
        UUID id = transactions.execute(status -> repository.saveAndFlush(new SampleRecord("v1")).getId());
        transactions.executeWithoutResult(status -> {
            SampleRecord managed = repository.findById(id).orElseThrow();
            managed.setName("v2");
            repository.saveAndFlush(managed);
        });
        transactions.executeWithoutResult(status -> repository.deleteById(id));

        List<EntityRevision> history = historyReader.read(SampleRecord.class, id,
                record -> Map.of("name", record.getName()));

        assertThat(history).extracting(EntityRevision::kind)
                .containsExactly(RevisionKind.DELETED, RevisionKind.UPDATED, RevisionKind.CREATED);
        assertThat(history).extracting(EntityRevision::changedBy).containsOnly(SystemActorProvider.SYSTEM_ACTOR);
        assertThat(history.get(0).changes()).containsExactly(new FieldChange("name", "v2", null));
        assertThat(history.get(1).changes()).containsExactly(new FieldChange("name", "v1", "v2"));
        assertThat(history.get(2).changes()).containsExactly(new FieldChange("name", null, "v1"));
        assertThat(history.get(0).revision()).isGreaterThan(history.get(1).revision());
    }

    @Test
    void historyReaderReturnsEmptyListForUnknownId() {
        assertThat(historyReader.read(SampleRecord.class, UUID.randomUUID(), record -> Map.of())).isEmpty();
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
