package org.opencommerce.notification.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminOnly;
import org.opencommerce.identity.RequireModule;
import org.opencommerce.notification.dto.EmailLogPage;
import org.opencommerce.notification.dto.EmailLogView;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.dto.TestEmailRequest;
import org.opencommerce.notification.service.SentEmailAdminService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping("/api/admin/emails")
@RequireModule(AdminModule.EMAILS)
public class SentEmailAdminController {

    private final SentEmailAdminService sentEmailAdminService;

    public SentEmailAdminController(SentEmailAdminService sentEmailAdminService) {
        this.sentEmailAdminService = sentEmailAdminService;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public EmailLogPage list(
            @RequestParam(required = false) EmailStatus status,
            @RequestParam(required = false) String recipient,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return sentEmailAdminService.list(status, recipient, page, size);
    }

    @PostMapping(path = "/{id}/resend", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public EmailLogView resend(@PathVariable UUID id) {
        return sentEmailAdminService.resend(id);
    }

    @AdminOnly
    @PostMapping(path = "/test", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public EmailLogView sendTest(@Valid @RequestBody TestEmailRequest request) {
        return sentEmailAdminService.sendTest(request.recipient());
    }
}
