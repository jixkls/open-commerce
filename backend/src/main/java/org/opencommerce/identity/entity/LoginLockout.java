package org.opencommerce.identity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Table(name = "login_lockout")
public class LoginLockout extends BaseEntity {

    public static final int MAX_SCOPE_KEY_LENGTH = 100;

    private static final Duration FIRST_LOCK = Duration.ofMinutes(1);
    private static final Duration MAX_LOCK = Duration.ofHours(1);
    // Already past MAX_LOCK; capping the exponent keeps the shift from overflowing.
    private static final int MAX_DOUBLINGS = 6;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 20)
    private LockoutScope scopeType;

    @Column(name = "scope_key", nullable = false, length = MAX_SCOPE_KEY_LENGTH)
    private String scopeKey;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "window_started_at", nullable = false)
    private Instant windowStartedAt;

    protected LoginLockout() {
    }

    public LoginLockout(LockoutScope scopeType, String scopeKey, Instant now) {
        this.scopeType = scopeType;
        this.scopeKey = scopeKey;
        this.windowStartedAt = now;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /** Counts one attempt as a failure; callers must check {@link #isLocked(Instant)} first. */
    public void registerAttempt(Instant now) {
        if (failedAttempts == 0 || !now.isBefore(countingSince().plus(scopeType.getWindow()))) {
            clear();
            windowStartedAt = now;
        } else {
            // Folds an ended lock into the window start, so that undoAttempt() cannot make the count expire earlier.
            windowStartedAt = countingSince();
        }
        failedAttempts++;
        if (failedAttempts >= scopeType.getMaxFailures()) {
            lockedUntil = now.plus(lockDuration());
        }
    }

    public void undoAttempt() {
        failedAttempts = Math.max(0, failedAttempts - 1);
        lockedUntil = null;
    }

    public void clear() {
        failedAttempts = 0;
        lockedUntil = null;
    }

    private Instant countingSince() {
        return lockedUntil != null && lockedUntil.isAfter(windowStartedAt) ? lockedUntil : windowStartedAt;
    }

    private Duration lockDuration() {
        int doublings = Math.min(failedAttempts - scopeType.getMaxFailures(), MAX_DOUBLINGS);
        Duration duration = FIRST_LOCK.multipliedBy(1L << doublings);
        return duration.compareTo(MAX_LOCK) > 0 ? MAX_LOCK : duration;
    }

    public LockoutScope getScopeType() {
        return scopeType;
    }

    public String getScopeKey() {
        return scopeKey;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getWindowStartedAt() {
        return windowStartedAt;
    }
}
