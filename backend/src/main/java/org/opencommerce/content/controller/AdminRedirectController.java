package org.opencommerce.content.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.opencommerce.content.dto.AdminRedirectResponse;
import org.opencommerce.content.dto.CreateRedirectRequest;
import org.opencommerce.content.dto.UpdateRedirectRequest;
import org.opencommerce.content.dto.UpdateRedirectStatusRequest;
import org.opencommerce.content.service.Redirect301Service;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.RequireModule;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/api/admin/redirects")
@RequireModule(AdminModule.CONTENT)
public class AdminRedirectController {

    private final Redirect301Service service;

    public AdminRedirectController(Redirect301Service service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    List<AdminRedirectResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active) {
        return service.listForAdmin(search, active);
    }

    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    AdminRedirectResponse get(@PathVariable UUID id) {
        return service.getForAdmin(id);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AdminRedirectResponse create(@Valid @RequestBody CreateRedirectRequest request) {
        return service.create(request);
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    AdminRedirectResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateRedirectRequest request) {
        return service.update(id, request);
    }

    @PatchMapping(path = "/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    AdminRedirectResponse updateStatus(@PathVariable UUID id,
            @Valid @RequestBody UpdateRedirectStatusRequest request) {
        return service.updateStatus(id, request.active());
    }
}
