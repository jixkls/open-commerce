package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

class AdminUserDetailsServiceTest {

    private final AdminUserRepository adminUserRepository = mock(AdminUserRepository.class);
    private final AdminUserDetailsService adminUserDetailsService = new AdminUserDetailsService(adminUserRepository);

    @Test
    void ownerAndAdminReceiveRoleAndAllModuleAuthorities() {
        for (AdminRole role : List.of(AdminRole.OWNER, AdminRole.ADMIN)) {
            when(adminUserRepository.findByEmail("a@b.com"))
                    .thenReturn(Optional.of(new AdminUser("Ana", "a@b.com", "hash", role)));

            UserDetails userDetails = adminUserDetailsService.loadUserByUsername("a@b.com");

            List<String> expected = new ArrayList<>();
            expected.add("ROLE_" + role.name());
            for (AdminModule module : AdminModule.values()) {
                expected.add(module.authority());
            }
            assertThat(userDetails.getUsername()).isEqualTo("a@b.com");
            assertThat(userDetails.getPassword()).isEqualTo("hash");
            assertThat(userDetails.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                    .containsExactlyInAnyOrderElementsOf(expected);
            assertThat(userDetails.isEnabled()).isTrue();
        }
    }

    @Test
    void managerAndOperatorReceiveOnlyGrantedModuleAuthorities() {
        when(adminUserRepository.findByEmail("m@b.com"))
                .thenReturn(Optional.of(new AdminUser("Maria", "m@b.com", "hash", AdminRole.MANAGER,
                        Set.of(AdminModule.CATALOG, AdminModule.ORDERS))));
        when(adminUserRepository.findByEmail("o@b.com"))
                .thenReturn(Optional.of(new AdminUser("Pedro", "o@b.com", "hash", AdminRole.OPERATOR,
                        Set.of(AdminModule.ORDERS))));

        assertThat(adminUserDetailsService.loadUserByUsername("m@b.com").getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_MANAGER", "MODULE_CATALOG", "MODULE_ORDERS");
        assertThat(adminUserDetailsService.loadUserByUsername("o@b.com").getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_OPERATOR", "MODULE_ORDERS");
    }

    @Test
    void inactiveUserIsDisabled() throws Exception {
        AdminUser adminUser = new AdminUser("Ana", "a@b.com", "hash", AdminRole.OPERATOR);
        var activeField = AdminUser.class.getDeclaredField("active");
        activeField.setAccessible(true);
        activeField.set(adminUser, false);
        when(adminUserRepository.findByEmail("a@b.com")).thenReturn(Optional.of(adminUser));

        assertThat(adminUserDetailsService.loadUserByUsername("a@b.com").isEnabled()).isFalse();
    }

    @Test
    void looksUpNormalizedEmail() {
        when(adminUserRepository.findByEmail("a@b.com"))
                .thenReturn(Optional.of(new AdminUser("Ana", "a@b.com", "hash", AdminRole.OWNER)));

        adminUserDetailsService.loadUserByUsername(" A@B.COM ");

        verify(adminUserRepository).findByEmail("a@b.com");
    }

    @Test
    void unknownEmailThrowsUsernameNotFound() {
        when(adminUserRepository.findByEmail("x@y.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminUserDetailsService.loadUserByUsername("x@y.com"))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}
