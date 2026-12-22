package org.opencommerce.shared.event;

import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
public class EventResubmissionConfig {

    private final FailedEventPublications failedEventPublications;
    private final IncompleteEventPublications incompleteEventPublications;
    private final EventResubmissionProperties properties;

    public EventResubmissionConfig(
            FailedEventPublications failedEventPublications,
            IncompleteEventPublications incompleteEventPublications,
            EventResubmissionProperties properties) {
        this.failedEventPublications = failedEventPublications;
        this.incompleteEventPublications = incompleteEventPublications;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${opencommerce.events.resubmission.fixed-delay:60s}")
    public void resubmitEvents() {
        failedEventPublications.resubmit(ResubmissionOptions.defaults().withMinAge(properties.failedMinAge()));
        incompleteEventPublications.resubmitIncompletePublicationsOlderThan(properties.incompleteOlderThan());
    }
}
