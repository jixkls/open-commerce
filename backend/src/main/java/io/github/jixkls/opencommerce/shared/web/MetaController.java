package io.github.jixkls.opencommerce.shared.web;

import io.github.jixkls.opencommerce.shared.config.StoreProperties;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/store")
public class MetaController {

    private final StoreProperties storeProperties;

    public MetaController(StoreProperties storeProperties) {
        this.storeProperties = storeProperties;
    }

    @GetMapping(path = "/meta", produces = MediaType.APPLICATION_JSON_VALUE)
    StoreMetaResponse meta() {
        return new StoreMetaResponse(storeProperties.name(), storeProperties.currency());
    }
}
