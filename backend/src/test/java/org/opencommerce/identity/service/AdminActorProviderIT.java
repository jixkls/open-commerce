package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.OpenCommerceApplication;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.shared.persistence.CurrentActorProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testfixture.base.SampleRecord;
import org.testfixture.base.SampleRecordRepository;

@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/base")
@Import({TestcontainersConfiguration.class, AdminActorProviderIT.FixturePersistenceConfig.class})
class AdminActorProviderIT {

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = {OpenCommerceApplication.class, SampleRecord.class})
    @EnableJpaRepositories(basePackageClasses = {OpenCommerceApplication.class, SampleRecordRepository.class})
    static class FixturePersistenceConfig {
    }

    @Autowired
    CurrentActorProvider actorProvider;

    @Autowired
    SampleRecordRepository repository;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcClient jdbc;

    @AfterEach
    void tearDown() {
        // audit_revision and sample_record_aud are append-only: assertions filter by the record of each test.
        SecurityContextHolder.clearContext();
    }

    @Test
    void injectedActorProviderIsTheAdminOne() {
        assertThat(actorProvider).isInstanceOf(AdminActorProvider.class);
    }

    @Test
    void revisionRecordsSignedInAdminEmail() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("owner@example.com", null, List.of()));

        UUID id = transactions.execute(status -> repository.saveAndFlush(new SampleRecord("signed")).getId());

        assertThat(revisionAuthors(id)).containsExactly("owner@example.com");
    }

    @Test
    void revisionRecordsSystemWithoutLogin() {
        UUID id = transactions.execute(status -> repository.saveAndFlush(new SampleRecord("anonymous")).getId());

        assertThat(revisionAuthors(id)).containsExactly("system");
    }

    private List<String> revisionAuthors(UUID recordId) {
        return jdbc.sql("""
                        SELECT r.changed_by
                        FROM audit_revision r
                        JOIN sample_record_aud a ON a.rev = r.id
                        WHERE a.id = :id
                        ORDER BY r.id
                        """)
                .param("id", recordId)
                .query(String.class)
                .list();
    }
}
