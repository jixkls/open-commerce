package org.opencommerce.notification.service;

import org.opencommerce.notification.EmailComposer;
import org.opencommerce.notification.dto.ComposedEmail;
import org.opencommerce.notification.dto.EmailContext;
import org.opencommerce.shared.config.StoreProperties;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

@Component
class TestEmailComposer implements EmailComposer {

    static final String TEMPLATE = "TEST";

    private final ITemplateEngine templateEngine;
    private final StoreProperties storeProperties;

    TestEmailComposer(ITemplateEngine templateEngine, StoreProperties storeProperties) {
        this.templateEngine = templateEngine;
        this.storeProperties = storeProperties;
    }

    @Override
    public String template() {
        return TEMPLATE;
    }

    @Override
    public ComposedEmail compose(EmailContext context) {
        Context templateContext = new Context();
        templateContext.setVariable("storeName", storeProperties.name());
        String html = templateEngine.process("email/test", templateContext);
        return new ComposedEmail("E-mail de teste — " + storeProperties.name(), html);
    }
}
