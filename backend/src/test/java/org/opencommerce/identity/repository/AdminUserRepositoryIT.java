package org.opencommerce.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminModule;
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
        adminUserRepository.saveAndFlush(new AdminUser("Admin", " Admin@Example.com ", "hash", AdminRole.ADMIN));

        AdminUser found = adminUserRepository.findByEmail("admin@example.com").orElseThrow();

        assertThat(found.getEmail()).isEqualTo("admin@example.com");
        assertThat(found.getRole()).isEqualTo(AdminRole.ADMIN);
        assertThat(found.isActive()).isTrue();
    }

    @Test
    void persistsGrantedModulesForManagerAndOperatorOnly() {
        AdminUser manager = adminUserRepository.saveAndFlush(new AdminUser(
                "Manager", "manager@example.com", "hash", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG, AdminModule.ORDERS)));
        AdminUser operator = adminUserRepository.saveAndFlush(new AdminUser(
                "Operator", "operator@example.com", "hash", AdminRole.OPERATOR,
                Set.of(AdminModule.ORDERS)));
        AdminUser admin = adminUserRepository.saveAndFlush(new AdminUser(
                "Admin", "admin@example.com", "hash", AdminRole.ADMIN,
                Set.of(AdminModule.COUPONS)));

        AdminUser reloadedManager = adminUserRepository.findByEmail(manager.getEmail()).orElseThrow();
        AdminUser reloadedOperator = adminUserRepository.findByEmail(operator.getEmail()).orElseThrow();
        AdminUser reloadedAdmin = adminUserRepository.findByEmail(admin.getEmail()).orElseThrow();

        assertThat(reloadedManager.getGrantedModules())
                .containsExactlyInAnyOrder(AdminModule.CATALOG, AdminModule.ORDERS);
        assertThat(reloadedManager.effectiveModules())
                .containsExactlyInAnyOrder(AdminModule.CATALOG, AdminModule.ORDERS);
        assertThat(reloadedOperator.getGrantedModules()).containsExactlyInAnyOrder(AdminModule.ORDERS);
        assertThat(reloadedAdmin.getGrantedModules()).isEmpty();
        assertThat(reloadedAdmin.effectiveModules()).containsExactlyInAnyOrder(AdminModule.values());
        assertThat(jdbc.sql("SELECT count(*) FROM admin_user_module WHERE admin_user_id = :id")
                .param("id", admin.getId()).query(Long.class).single()).isZero();
    }

    @Test
    void databaseAcceptsEveryAdminModule() {
        AdminUser manager = adminUserRepository.saveAndFlush(new AdminUser(
                "Manager", "all-modules@example.com", "hash", AdminRole.MANAGER,
                Set.of(AdminModule.values())));

        AdminUser reloaded = adminUserRepository.findByEmail(manager.getEmail()).orElseThrow();

        assertThat(reloaded.getGrantedModules()).containsExactlyInAnyOrder(AdminModule.values());
    }

    @Test
    void replacesGrantedModulesInPlaceWithoutBumpingVersionWhenUnchanged() {
        AdminUser manager = adminUserRepository.saveAndFlush(new AdminUser(
                "Manager", "diff@example.com", "hash", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG, AdminModule.ORDERS)));
        long initialVersion = manager.getVersion();

        AdminUser unchanged = adminUserRepository.findByEmail(manager.getEmail()).orElseThrow();
        unchanged.replaceGrantedModules(Set.of(AdminModule.ORDERS, AdminModule.CATALOG));
        AdminUser afterNoOp = adminUserRepository.saveAndFlush(unchanged);
        assertThat(afterNoOp.getVersion()).isEqualTo(initialVersion);
        assertThat(afterNoOp.getGrantedModules()).containsExactlyInAnyOrder(AdminModule.CATALOG, AdminModule.ORDERS);

        afterNoOp.replaceGrantedModules(Set.of(AdminModule.ORDERS, AdminModule.COUPONS));
        adminUserRepository.saveAndFlush(afterNoOp);

        AdminUser reloaded = adminUserRepository.findByEmail(manager.getEmail()).orElseThrow();
        assertThat(reloaded.getGrantedModules()).containsExactlyInAnyOrder(AdminModule.ORDERS, AdminModule.COUPONS);
    }

    @Test
    void rejectsInvalidModuleDuplicateModuleAndDirectDelete() {
        AdminUser manager = adminUserRepository.saveAndFlush(new AdminUser(
                "Manager", "manager@example.com", "hash", AdminRole.MANAGER,
                Set.of(AdminModule.CATALOG)));

        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO admin_user_module (admin_user_id, module) VALUES (:id, 'INVALID_MODULE')
                        """).param("id", manager.getId()).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO admin_user_module (admin_user_id, module) VALUES (:id, 'CATALOG')
                        """).param("id", manager.getId()).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM admin_user WHERE id = :id")
                .param("id", manager.getId()).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void rejectsDuplicateEmail() {
        adminUserRepository.saveAndFlush(new AdminUser("First", "duplicate@example.com", "hash", AdminRole.ADMIN));

        assertThatThrownBy(() -> adminUserRepository.saveAndFlush(
                new AdminUser("Second", "DUPLICATE@example.com", "hash", AdminRole.ADMIN)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsUnknownAndLegacyOwnerRolesInDatabase() {
        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO admin_user (id, created_at, updated_at, version, name, email, password_hash, role)
                        VALUES (gen_random_uuid(), now(), now(), 0, 'Root', 'root@example.com', 'hash', 'ROOT')
                        """)
                .update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO admin_user (id, created_at, updated_at, version, name, email, password_hash, role)
                        VALUES (gen_random_uuid(), now(), now(), 0, 'Owner', 'owner@example.com', 'hash', 'OWNER')
                        """)
                .update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void existsByRoleSeesInactiveAdmin() {
        assertThat(adminUserRepository.existsByRole(AdminRole.ADMIN)).isFalse();

        AdminUser admin = adminUserRepository.saveAndFlush(
                new AdminUser("Inactive Admin", "inactive-admin@example.com", "hash", AdminRole.ADMIN));
        jdbc.sql("UPDATE admin_user SET active = false WHERE id = :id").param("id", admin.getId()).update();

        assertThat(adminUserRepository.existsByRole(AdminRole.ADMIN)).isTrue();
    }
}
