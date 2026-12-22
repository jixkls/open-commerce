package org.opencommerce.shared.event;

import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EventResubmissionJob {

    private final FailedEventPublications failedEventPublications;
    private final EventResubmissionProperties properties;

    public EventResubmissionJob(
            FailedEventPublications failedEventPublications,
            EventResubmissionProperties properties) {
        this.failedEventPublications = failedEventPublications;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${opencommerce.events.resubmission.fixed-delay:60s}")
    public void resubmitFailedEvents() {
        failedEventPublications.resubmit(
                ResubmissionOptions.defaults().withMinAge(properties.failedMinAge()));
    }
}
