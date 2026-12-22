package org.opencommerce.storage.integration.local;

import io.swagger.v3.oas.annotations.Hidden;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
@ConditionalOnBean(LocalStorageService.class)
class LocalMediaController {

    private static final String IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable";

    private final LocalStorageService storageService;

    LocalMediaController(LocalStorageService storageService) {
        this.storageService = storageService;
    }

    @GetMapping("/media/{*key}")
    ResponseEntity<byte[]> getMedia(@PathVariable String key) {
        String normalizedKey = key.startsWith("/") ? key.substring(1) : key;
        Optional<byte[]> content;
        try {
            content = storageService.readPublic(normalizedKey);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.notFound().build();
        }
        if (content.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        MediaType mediaType = MediaTypeFactory.getMediaType(normalizedKey)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header("Cache-Control", IMMUTABLE_CACHE_CONTROL)
                .header("X-Content-Type-Options", "nosniff")
                .body(content.get());
    }
}
