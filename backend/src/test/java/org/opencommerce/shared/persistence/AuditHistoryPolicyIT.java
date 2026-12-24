package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.EntityType;
import java.util.List;
import org.hibernate.envers.Audited;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.testfixture.base.SampleRecord;
import org.testfixture.base.SampleRecordRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/base")
@Import({TestcontainersConfiguration.class, BaseEntityIT.FixturePersistenceConfig.class})
class AuditHistoryPolicyIT {

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    SampleRecordRepository repository;

    @Autowired
    TransactionTemplate transactions;

    @Test
    void everyAuditedEntityHasItsAudTable() {
        List<String> audTables = entityManagerFactory.getMetamodel().getEntities().stream()
                .map(EntityType::getJavaType)
                // Envers registers its own *_AUD entities as dynamic maps, without a Java class.
                .filter(type -> type != null && type.isAnnotationPresent(Audited.class))
                .map(type -> type.getAnnotation(Table.class).name() + "_aud")
                .toList();

        assertThat(audTables).contains("sample_record_aud");
        List<String> existing = jdbc.sql("""
                        SELECT table_name FROM information_schema.tables
                        WHERE table_schema = current_schema()
                        """)
                .query(String.class)
                .list();
        assertThat(existing).containsAll(audTables);
    }

    @Test
    void everyHistoryTableIsAppendOnly() {
        List<String> historyTables = historyTables();
        assertThat(historyTables)
                .contains("audit_revision", "audit_log", "sample_record_aud")
                .doesNotContain("admin_user_aud");

        // pg_trigger.tgtype bits: 1 ROW, 2 BEFORE, 8 DELETE, 16 UPDATE, 32 TRUNCATE.
        List<String> unguarded = jdbc.sql("""
                        SELECT c.relname
                        FROM pg_class c
                        JOIN pg_namespace n ON n.oid = c.relnamespace
                        WHERE n.nspname = current_schema()
                          AND c.relkind = 'r'
                          AND (c.relname LIKE 'audit\\_%' OR c.relname LIKE '%\\_aud')
                          AND NOT (
                              EXISTS (SELECT 1 FROM pg_trigger t JOIN pg_proc p ON p.oid = t.tgfoid
                                      WHERE t.tgrelid = c.oid AND p.proname = 'forbid_update_delete'
                                        AND t.tgtype & 1 = 1 AND t.tgtype & 2 = 2
                                        AND t.tgtype & 8 = 8 AND t.tgtype & 16 = 16)
                              AND EXISTS (SELECT 1 FROM pg_trigger t JOIN pg_proc p ON p.oid = t.tgfoid
                                          WHERE t.tgrelid = c.oid AND p.proname = 'forbid_update_delete'
                                            AND t.tgtype & 1 = 0 AND t.tgtype & 2 = 2 AND t.tgtype & 32 = 32))
                        ORDER BY c.relname
                        """)
                .query(String.class)
                .list();

        assertThat(unguarded).isEmpty();
    }

    @Test
    void auditRevisionRejectsUpdateDeleteAndTruncate() {
        transactions.executeWithoutResult(status -> repository.saveAndFlush(new SampleRecord("guarded")));
        Long revision = jdbc.sql("SELECT max(id) FROM audit_revision").query(Long.class).single();

        assertAppendOnly("UPDATE audit_revision SET changed_by = 'tampered' WHERE id = " + revision);
        assertAppendOnly("DELETE FROM audit_revision WHERE id = " + revision);
        assertAppendOnly("TRUNCATE audit_revision CASCADE");
        assertThat(jdbc.sql("SELECT count(*) FROM audit_revision WHERE id = :id").param("id", revision)
                .query(Long.class).single()).isEqualTo(1L);
    }

    private void assertAppendOnly(String statement) {
        assertThatThrownBy(() -> jdbc.sql(statement).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    private List<String> historyTables() {
        return jdbc.sql("""
                        SELECT table_name FROM information_schema.tables
                        WHERE table_schema = current_schema()
                          AND table_type = 'BASE TABLE'
                          AND (table_name LIKE 'audit\\_%' OR table_name LIKE '%\\_aud')
                        """)
                .query(String.class)
                .list();
    }
}
