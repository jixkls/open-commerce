package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.opencommerce.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Import(TestcontainersConfiguration.class)
class ForeignKeyPolicyIT {

    @Autowired
    JdbcClient jdbc;

    @Test
    void noForeignKeyCascadesOrSetsNull() {
        List<String> offending = jdbc.sql("""
                        SELECT constraint_name || ' (' || delete_rule || '/' || update_rule || ')'
                        FROM information_schema.referential_constraints
                        WHERE constraint_schema = current_schema()
                          -- Sessions are temporary data: Spring Session deletes only the session row
                          -- and relies on this cascade to remove its attributes.
                          AND constraint_name <> 'spring_session_attributes_fk'
                          AND (delete_rule IN ('CASCADE', 'SET NULL')
                               OR update_rule IN ('CASCADE', 'SET NULL'))
                        """)
                .query(String.class)
                .list();

        assertThat(offending).isEmpty();
    }
}
