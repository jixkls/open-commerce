package org.opencommerce.identity.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.shared.persistence.EntityHistoryReader;
import org.opencommerce.shared.persistence.EntityRevision;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminUserHistoryService {

    private final AdminUserRepository adminUserRepository;
    private final EntityHistoryReader entityHistoryReader;

    public AdminUserHistoryService(AdminUserRepository adminUserRepository, EntityHistoryReader entityHistoryReader) {
        this.adminUserRepository = adminUserRepository;
        this.entityHistoryReader = entityHistoryReader;
    }

    @Transactional(readOnly = true)
    public List<EntityRevision> history(UUID adminUserId) {
        if (!adminUserRepository.existsById(adminUserId)) {
            throw new NotFoundException("admin-user-not-found", "Admin user not found");
        }
        return entityHistoryReader.read(AdminUser.class, adminUserId, AdminUserHistoryService::snapshot);
    }

    /** Fields shown in the history; the password hash is @NotAudited and never leaves the module. */
    public static Map<String, Object> snapshot(AdminUser adminUser) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("name", adminUser.getName());
        snapshot.put("email", adminUser.getEmail());
        snapshot.put("role", adminUser.getRole());
        snapshot.put("active", adminUser.isActive());
        return snapshot;
    }
}
