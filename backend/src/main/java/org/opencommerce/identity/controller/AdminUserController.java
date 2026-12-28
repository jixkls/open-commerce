package org.opencommerce.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.CanManageUsers;
import org.opencommerce.identity.dto.AdminUserDetailResponse;
import org.opencommerce.identity.dto.AdminUserPageResponse;
import org.opencommerce.identity.dto.CreateAdminUserRequest;
import org.opencommerce.identity.dto.UpdateAdminUserRequest;
import org.opencommerce.identity.service.AdminUserManagementService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping("/api/admin/users")
@CanManageUsers
public class AdminUserController {

    static final int MAX_PAGE_SIZE = 100;

    private final AdminUserManagementService service;

    public AdminUserController(AdminUserManagementService service) {
        this.service = service;
    }

    @Operation(operationId = "listAdminUsers")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserPageResponse list(
            @RequestParam(required = false) AdminRole role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return service.search(role, active, page, size);
    }

    @Operation(operationId = "getAdminUser")
    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserDetailResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "createAdminUser")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminUserDetailResponse create(@Valid @RequestBody CreateAdminUserRequest request) {
        return service.create(request);
    }

    @Operation(operationId = "updateAdminUser")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserDetailResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateAdminUserRequest request) {
        return service.update(id, request);
    }

    @Operation(operationId = "deactivateAdminUser")
    @PostMapping(path = "/{id}/deactivate", produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserDetailResponse deactivate(@PathVariable UUID id) {
        return service.deactivate(id);
    }

    @Operation(operationId = "activateAdminUser")
    @PostMapping(path = "/{id}/activate", produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserDetailResponse activate(@PathVariable UUID id) {
        return service.activate(id);
    }

    @Operation(operationId = "resetAdminUserTwoFactor")
    @PostMapping(path = "/{id}/2fa/reset", produces = MediaType.APPLICATION_JSON_VALUE)
    AdminUserDetailResponse resetTwoFactor(@PathVariable UUID id) {
        return service.resetTwoFactor(id);
    }
}
