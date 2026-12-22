package org.opencommerce;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
@PropertySource("classpath:mailpit.properties")
public class TestcontainersConfiguration {

    private static final String TEST_ENCRYPTION_KEY = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    }

    @Bean
    DynamicPropertyRegistrar testSecurityProperties() {
        return registry -> registry.add("opencommerce.security.encryption-key", () -> TEST_ENCRYPTION_KEY);
    }

    // Keep in sync with the Mailpit image in docker-compose.yml.
    @Bean
    GenericContainer<?> mailpitContainer() {
        return new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.35.1")).withExposedPorts(1025, 8025);
    }

    /**
     * Always exposes the MAILPIT_* placeholders that spring.mail.* resolves (see mailpit.properties and
     * application-dev.yml). Outside the dev profile it also sets the e-mail sender address.
     */
    @Bean
    DynamicPropertyRegistrar mailpitProperties(GenericContainer<?> mailpitContainer, Environment environment) {
        return registry -> {
            registry.add("MAILPIT_HOST", mailpitContainer::getHost);
            registry.add("MAILPIT_SMTP_PORT", () -> mailpitContainer.getMappedPort(1025));
            if (!environment.matchesProfiles("dev")) {
                registry.add("opencommerce.email.from", () -> "open-commerce <no-reply@example.com>");
            }
        };
    }
}
