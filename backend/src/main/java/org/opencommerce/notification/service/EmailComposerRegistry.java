package org.opencommerce.notification.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.opencommerce.notification.EmailComposer;
import org.springframework.stereotype.Component;

@Component
class EmailComposerRegistry {

    private final Map<String, EmailComposer> composersByTemplate = new HashMap<>();

    EmailComposerRegistry(List<EmailComposer> composers) {
        for (EmailComposer composer : composers) {
            if (composersByTemplate.put(composer.template(), composer) != null) {
                throw new IllegalStateException("Duplicate e-mail template: " + composer.template());
            }
        }
    }

    EmailComposer find(String template) {
        EmailComposer composer = composersByTemplate.get(template);
        if (composer == null) {
            throw new IllegalArgumentException("Unknown e-mail template: " + template);
        }
        return composer;
    }
}
