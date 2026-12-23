package org.opencommerce.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("opencommerce.admin.bootstrap")
public record AdminBootstrapProperties(
        @DefaultValue("") String email,
        @DefaultValue("") String name,
        @DefaultValue("") String password) {
}
