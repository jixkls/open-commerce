package org.opencommerce.shared.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Import(TestcontainersConfiguration.class)
class WebhookReceiptServiceIT {

    @Autowired
    WebhookReceiptService webhookReceiptService;

    @Autowired
    WebhookReceiptRepository webhookReceiptRepository;

    @AfterEach
    void tearDown() {
        webhookReceiptRepository.deleteAll();
    }

    @Test
    void registersFirstDeliveryOnly() {
        AtomicInteger actionRuns = new AtomicInteger();
        Runnable action = actionRuns::incrementAndGet;

        assertThat(webhookReceiptService.processFirstTime(WebhookProvider.RESEND, "evt-1", action)).isTrue();
        assertThat(webhookReceiptService.processFirstTime(WebhookProvider.RESEND, "evt-1", action)).isFalse();
        assertThat(webhookReceiptService.processFirstTime(WebhookProvider.MERCADO_PAGO, "evt-1", action)).isTrue();
        assertThat(actionRuns).hasValue(2);
    }
}
