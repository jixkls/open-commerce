package org.opencommerce.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.entity.AdminUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Import(TestcontainersConfiguration.class)
class AdminUserRepositoryIT {

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    @AfterEach
    void cleanAdminUsers() {
        adminUserRepository.deleteAll();
    }

    @Test
    void savesAndFindsByNormalizedEmail() {
        adminUserRepository.saveAndFlush(new AdminUser("Owner", " Owner@Example.com ", "hash", AdminRole.OWNER));

        AdminUser found = adminUserRepository.findByEmail("owner@example.com").orElseThrow();

        assertThat(found.getEmail()).isEqualTo("owner@example.com");
        assertThat(found.getRole()).isEqualTo(AdminRole.OWNER);
        assertThat(found.isActive()).isTrue();
    }

    @Test
    void rejectsDuplicateEmail() {
        adminUserRepository.saveAndFlush(new AdminUser("First", "duplicate@example.com", "hash", AdminRole.ADMIN));

        assertThatThrownBy(() -> adminUserRepository.saveAndFlush(
                new AdminUser("Second", "DUPLICATE@example.com", "hash", AdminRole.ADMIN)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsUnknownRoleInDatabase() {
        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO admin_user (id, created_at, updated_at, version, name, email, password_hash, role)
                        VALUES (gen_random_uuid(), now(), now(), 0, 'Root', 'root@example.com', 'hash', 'ROOT')
                        """)
                .update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void existsByRoleSeesInactiveOwner() {
        assertThat(adminUserRepository.existsByRole(AdminRole.OWNER)).isFalse();

        AdminUser owner = adminUserRepository.saveAndFlush(
                new AdminUser("Inactive Owner", "inactive-owner@example.com", "hash", AdminRole.OWNER));
        jdbc.sql("UPDATE admin_user SET active = false WHERE id = :id").param("id", owner.getId()).update();

        assertThat(adminUserRepository.existsByRole(AdminRole.OWNER)).isTrue();
    }
}
