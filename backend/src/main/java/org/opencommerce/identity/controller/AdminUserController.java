package org.opencommerce.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.RequireModule;
import org.opencommerce.identity.service.AdminUserHistoryService;
import org.opencommerce.shared.persistence.EntityRevision;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping("/api/admin/users")
@RequireModule(AdminModule.AUDIT)
public class AdminUserController {

    private final AdminUserHistoryService adminUserHistoryService;

    public AdminUserController(AdminUserHistoryService adminUserHistoryService) {
        this.adminUserHistoryService = adminUserHistoryService;
    }

    /** Envers history of one admin user, newest first. */
    @Operation(operationId = "getAdminUserHistory")
    @GetMapping(path = "/{id}/history", produces = MediaType.APPLICATION_JSON_VALUE)
    List<EntityRevision> history(@PathVariable UUID id) {
        return adminUserHistoryService.history(id);
    }
}
