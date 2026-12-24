package org.opencommerce.identity;

import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;

// audit_log is append-only and references admin_user with ON DELETE RESTRICT: admins with entries must be kept.
public final class AdminUserFixtures {

    private AdminUserFixtures() {
    }

    public static AdminUser ensure(AdminUserRepository adminUserRepository, AdminUser adminUser) {
        return adminUserRepository.findByEmail(adminUser.getEmail())
                .orElseGet(() -> adminUserRepository.saveAndFlush(adminUser));
    }

    public static void deleteWithoutAuditTrail(JdbcClient jdbc) {
        jdbc.sql("DELETE FROM admin_user_module WHERE admin_user_id NOT IN (SELECT admin_user_id FROM audit_log)")
                .update();
        jdbc.sql("DELETE FROM admin_user WHERE id NOT IN (SELECT admin_user_id FROM audit_log)").update();
    }
}
