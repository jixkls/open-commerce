package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.opencommerce.identity.repository.LoginLockoutRepository;

class LoginLockoutPurgeJobTest {

    private final LoginLockoutRepository loginLockoutRepository = mock(LoginLockoutRepository.class);
    private final LoginLockoutPurgeJob loginLockoutPurgeJob = new LoginLockoutPurgeJob(loginLockoutRepository);

    @Test
    void purgesRowsUntouchedForTwoDays() {
        Instant before = Instant.now();

        loginLockoutPurgeJob.purgeStaleLockouts();

        ArgumentCaptor<Instant> threshold = ArgumentCaptor.forClass(Instant.class);
        verify(loginLockoutRepository).deleteUpdatedBefore(threshold.capture());
        assertThat(threshold.getValue())
                .isBetween(before.minus(Duration.ofDays(2)), Instant.now().minus(Duration.ofDays(2)));
    }
}
