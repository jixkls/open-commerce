package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.EntityType;
import java.util.List;
import org.hibernate.envers.Audited;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Every {@code @Audited} entity ships its {@code *_aud} table, and every history table ({@code audit_*} and
 * {@code *_aud}) has the two {@code forbid_update_delete()} triggers of V4__append_only_guard.sql.
 */
@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/base")
@Import({TestcontainersConfiguration.class, BaseEntityIT.FixturePersistenceConfig.class})
class AuditHistoryPolicyIT {

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Autowired
    JdbcClient jdbc;

    @Test
    void everyAuditedEntityHasItsAudTable() {
        List<String> audTables = entityManagerFactory.getMetamodel().getEntities().stream()
                .map(EntityType::getJavaType)
                // Envers registers its own *_AUD entities as dynamic maps, without a Java class.
                .filter(type -> type != null && type.isAnnotationPresent(Audited.class))
                .map(type -> type.getAnnotation(Table.class).name() + "_aud")
                .toList();

        assertThat(audTables).contains("admin_user_aud", "sample_record_aud");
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
                .contains("audit_revision", "audit_log", "admin_user_aud", "sample_record_aud");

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
