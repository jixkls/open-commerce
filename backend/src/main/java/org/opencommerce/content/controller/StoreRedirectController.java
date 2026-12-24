package org.opencommerce.content.controller;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.opencommerce.content.dto.StoreRedirectResponse;
import org.opencommerce.content.service.Redirect301Service;
import org.opencommerce.content.service.RedirectHitRecorder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnWebApplication(type = Type.SERVLET)
@RestController
@RequestMapping("/api/store/redirects")
public class StoreRedirectController {

    private static final CacheControl PUBLIC_CACHE = CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic();

    private final Redirect301Service service;
    private final RedirectHitRecorder hitRecorder;

    public StoreRedirectController(Redirect301Service service, RedirectHitRecorder hitRecorder) {
        this.service = service;
        this.hitRecorder = hitRecorder;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<List<StoreRedirectResponse>> listActive() {
        return ResponseEntity.ok()
                .cacheControl(PUBLIC_CACHE)
                .body(service.listActiveForStore());
    }

    @PostMapping("/{id}/hit")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void recordHit(@PathVariable UUID id) {
        hitRecorder.recordHitAsync(id);
    }
}
