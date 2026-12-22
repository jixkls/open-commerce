package org.opencommerce.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opencommerce.notification.EmailComposer;
import org.opencommerce.notification.dto.ComposedEmail;

class EmailComposerRegistryTest {

    private static EmailComposer composerFor(String template) {
        return new EmailComposer() {
            @Override
            public String template() {
                return template;
            }

            @Override
            public ComposedEmail compose(org.opencommerce.notification.dto.EmailContext context) {
                return new ComposedEmail("subject", "<p>html</p>");
            }
        };
    }

    @Test
    void duplicateTemplateFailsAtStartup() {
        assertThatThrownBy(() -> new EmailComposerRegistry(List.of(composerFor("A"), composerFor("A"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Duplicate e-mail template: A");
    }

    @Test
    void unknownTemplateIsRejected() {
        EmailComposerRegistry emailComposerRegistry = new EmailComposerRegistry(List.of(composerFor("A")));

        assertThat(emailComposerRegistry.find("A").template()).isEqualTo("A");
        assertThatThrownBy(() -> emailComposerRegistry.find("B"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown e-mail template: B");
    }
}
