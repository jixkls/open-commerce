package org.opencommerce.identity.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.entity.AdminUser;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminUserRepository extends JpaRepository<AdminUser, UUID> {

    @EntityGraph(attributePaths = "grantedModules")
    Optional<AdminUser> findByEmail(String email);

    @EntityGraph(attributePaths = "grantedModules")
    Optional<AdminUser> findWithModulesById(UUID id);

    @EntityGraph(attributePaths = "grantedModules")
    List<AdminUser> findAllWithModulesByIdIn(Collection<UUID> ids);

    boolean existsByEmail(String email);

    boolean existsByRole(AdminRole role);
}
