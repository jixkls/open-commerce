package org.opencommerce.shared.event;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "opencommerce.events.resubmission")
public record EventResubmissionProperties(
        @DefaultValue("60s") Duration fixedDelay,
        @DefaultValue("5m") Duration incompleteOlderThan,
        @DefaultValue("0s") Duration failedMinAge) {
}
