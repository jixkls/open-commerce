package org.opencommerce.identity;

import java.time.Duration;

/** What failed logins are counted against, with the failures that trigger a lock and how long they are remembered. */
public enum LockoutScope {
    ADMIN_EMAIL(5, Duration.ofHours(24)),
    ADMIN_IP(20, Duration.ofHours(1)),
    ADMIN_2FA(5, Duration.ofHours(24));

    private final int maxFailures;
    private final Duration window;

    LockoutScope(int maxFailures, Duration window) {
        this.maxFailures = maxFailures;
        this.window = window;
    }

    public int getMaxFailures() {
        return maxFailures;
    }

    public Duration getWindow() {
        return window;
    }
}
