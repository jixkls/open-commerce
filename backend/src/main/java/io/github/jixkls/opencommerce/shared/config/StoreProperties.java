package io.github.jixkls.opencommerce.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("opencommerce.store")
public record StoreProperties(
        @DefaultValue("open-commerce") String name,
        @DefaultValue("BRL") String currency) {
}
