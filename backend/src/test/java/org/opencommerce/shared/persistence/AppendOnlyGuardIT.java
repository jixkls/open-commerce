package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.opencommerce.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/base")
@Import(TestcontainersConfiguration.class)
class AppendOnlyGuardIT {

    @Autowired
    JdbcClient jdbc;

    @Test
    void allowsInsertAndForbidsUpdateAndDelete() {
        UUID id = UUID.randomUUID();
        int inserted = jdbc.sql("INSERT INTO sample_history (id, status, occurred_at) VALUES (:id, :status, :occurredAt)")
                .param("id", id)
                .param("status", "CREATED")
                .param("occurredAt", Timestamp.from(Instant.now()))
                .update();

        assertThat(inserted).isEqualTo(1);

        assertThatThrownBy(() -> jdbc.sql("UPDATE sample_history SET status = 'TAMPERED' WHERE id = :id")
                .param("id", id)
                .update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM sample_history WHERE id = :id")
                .param("id", id)
                .update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");

        assertThatThrownBy(() -> jdbc.sql("TRUNCATE sample_history").update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only")
                .hasMessageContaining("TRUNCATE");

        Long count = jdbc.sql("SELECT COUNT(*) FROM sample_history WHERE id = :id")
                .param("id", id)
                .query(Long.class)
                .single();
        assertThat(count).isEqualTo(1L);
    }
}
