package org.opencommerce.identity.service;

import java.time.Duration;
import java.time.Instant;
import org.opencommerce.identity.repository.LoginLockoutRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class LoginLockoutPurgeJob {

    // Longer than any window plus lock. IPs and e-mails are personal data, so rows are not kept beyond their use.
    private static final Duration RETENTION = Duration.ofDays(2);

    private final LoginLockoutRepository loginLockoutRepository;

    public LoginLockoutPurgeJob(LoginLockoutRepository loginLockoutRepository) {
        this.loginLockoutRepository = loginLockoutRepository;
    }

    @Scheduled(fixedDelayString = "${opencommerce.identity.lockout-purge.fixed-delay:24h}")
    public void purgeStaleLockouts() {
        loginLockoutRepository.deleteUpdatedBefore(Instant.now().minus(RETENTION));
    }
}
