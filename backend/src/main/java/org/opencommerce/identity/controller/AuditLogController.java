package org.opencommerce.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.RequireModule;
import org.opencommerce.identity.dto.AuditLogPageResponse;
import org.opencommerce.identity.dto.AuditLogSearch;
import org.opencommerce.identity.service.AuditLogService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping("/api/admin/audit")
@RequireModule(AdminModule.AUDIT)
public class AuditLogController {

    static final int MAX_PAGE_SIZE = 100;

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    /** Newest first. {@code author} matches part of the e-mail or name; {@code from} inclusive, {@code to} exclusive. */
    @Operation(operationId = "searchAuditLog")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    AuditLogPageResponse search(
            @RequestParam(required = false) String author,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return auditLogService.search(new AuditLogSearch(author, entityType, entityId, action, from, to), page, size);
    }
}
