package org.opencommerce.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AdminAccessPolicyTest {

    @Test
    void enforcesFullRoleManagementMatrix() {
        assertThat(AdminRole.ADMIN.manageableRoles())
                .containsExactlyInAnyOrder(AdminRole.ADMIN, AdminRole.MANAGER, AdminRole.OPERATOR);
        assertThat(AdminRole.MANAGER.manageableRoles())
                .containsExactlyInAnyOrder(AdminRole.OPERATOR);
        assertThat(AdminRole.OPERATOR.manageableRoles()).isEmpty();

        assertThat(AdminAccessPolicy.canManageRole(AdminRole.ADMIN, null)).isFalse();
        assertThat(AdminAccessPolicy.canManageRole(null, AdminRole.OPERATOR)).isFalse();
        assertThat(AdminAccessPolicy.canManageRole(AdminRole.ADMIN, AdminRole.ADMIN)).isTrue();
        assertThat(AdminAccessPolicy.canManageRole(AdminRole.MANAGER, AdminRole.MANAGER)).isFalse();
        assertThat(AdminAccessPolicy.canManageRole(AdminRole.MANAGER, AdminRole.ADMIN)).isFalse();
    }

    @Test
    void roleCapabilitiesMatchHierarchy() {
        assertThat(AdminRole.ADMIN.hasAllModules()).isTrue();
        assertThat(AdminRole.MANAGER.hasAllModules()).isFalse();
        assertThat(AdminRole.OPERATOR.hasAllModules()).isFalse();

        assertThat(AdminRole.ADMIN.canManageUsers()).isTrue();
        assertThat(AdminRole.MANAGER.canManageUsers()).isTrue();
        assertThat(AdminRole.OPERATOR.canManageUsers()).isFalse();

        assertThat(AdminRole.ADMIN.authority()).isEqualTo("ROLE_ADMIN");
        assertThat(AdminRole.MANAGER.authority()).isEqualTo("ROLE_MANAGER");
        assertThat(AdminRole.OPERATOR.authority()).isEqualTo("ROLE_OPERATOR");
    }

    @Test
    void managerCanOnlyGrantSubsetOfOwnModulesToOperator() {
        Set<AdminModule> managerModules = Set.of(AdminModule.CATALOG, AdminModule.ORDERS);

        assertThat(AdminAccessPolicy.canAssign(
                AdminRole.MANAGER, managerModules, AdminRole.OPERATOR, Set.of(AdminModule.CATALOG))).isTrue();
        assertThat(AdminAccessPolicy.canAssign(
                AdminRole.MANAGER, managerModules, AdminRole.OPERATOR, managerModules)).isTrue();
        assertThat(AdminAccessPolicy.canAssign(
                AdminRole.MANAGER, managerModules, AdminRole.OPERATOR, Set.of(AdminModule.COUPONS))).isFalse();
        assertThat(AdminAccessPolicy.canAssign(
                AdminRole.MANAGER, managerModules, AdminRole.OPERATOR, Set.of(AdminModule.CATALOG, AdminModule.COUPONS)))
                .isFalse();
        assertThat(AdminAccessPolicy.canAssign(
                AdminRole.MANAGER, managerModules, AdminRole.MANAGER, Set.of(AdminModule.CATALOG))).isFalse();
        assertThat(AdminAccessPolicy.canAssign(
                AdminRole.MANAGER, managerModules, AdminRole.OPERATOR, null)).isFalse();
    }

    @Test
    void rejectsExplicitModulesForAdminAssignments() {
        Set<AdminModule> allModules = EnumSet.allOf(AdminModule.class);

        assertThat(AdminAccessPolicy.canAssign(AdminRole.ADMIN, allModules, AdminRole.ADMIN, Set.of())).isTrue();
        assertThat(AdminAccessPolicy.canAssign(AdminRole.ADMIN, allModules, AdminRole.ADMIN, null)).isTrue();
        assertThat(AdminAccessPolicy.canAssign(
                AdminRole.ADMIN, allModules, AdminRole.ADMIN, Set.of(AdminModule.CATALOG))).isFalse();
    }

    @Test
    void rejectsNullModuleElements() {
        Set<AdminModule> actorModules = Set.of(AdminModule.CATALOG);
        List<AdminModule> withNull = java.util.Arrays.asList(AdminModule.CATALOG, null);

        assertThat(AdminAccessPolicy.canGrantModules(actorModules, withNull)).isFalse();
        assertThatThrownBy(() -> AdminAccessPolicy.resolveStoredModules(AdminRole.OPERATOR, withNull))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(AdminAccessPolicy.resolveStoredModules(AdminRole.ADMIN, Set.of(AdminModule.CATALOG))).isEmpty();
    }
}
