package org.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.testfixture.broken.BrokenSchemaApp;
import org.hibernate.tool.schema.spi.SchemaManagementException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class SchemaValidationIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

    @Test
    void contextFailsWhenEntityHasUnmappedColumn() {
        SpringApplicationBuilder builder = new SpringApplicationBuilder(BrokenSchemaApp.class)
                .web(WebApplicationType.NONE);

        assertThatThrownBy(() -> builder.run(
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--spring.jpa.hibernate.ddl-auto=validate",
                "--spring.flyway.locations=classpath:db/migration",
                "--opencommerce.security.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="))
                .hasRootCauseInstanceOf(SchemaManagementException.class);
    }
}
