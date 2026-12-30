package org.opencommerce.identity.service;

import java.util.ArrayList;
import java.util.List;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AdminUserDetailsService implements UserDetailsService {

    private final AdminUserRepository adminUserRepository;

    public AdminUserDetailsService(AdminUserRepository adminUserRepository) {
        this.adminUserRepository = adminUserRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        AdminUser adminUser = adminUserRepository.findByEmail(AdminUser.normalizeEmail(username))
                .orElseThrow(() -> new UsernameNotFoundException("Admin user not found"));
        return toUserDetails(adminUser);
    }

    public UserDetails toUserDetails(AdminUser adminUser) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(adminUser.getRole().authority()));
        for (AdminModule module : adminUser.effectiveModulesSorted()) {
            authorities.add(new SimpleGrantedAuthority(module.authority()));
        }
        return User.withUsername(adminUser.getEmail())
                .password(adminUser.getPasswordHash())
                .authorities(authorities)
                .disabled(!adminUser.isActive())
                .build();
    }
}
