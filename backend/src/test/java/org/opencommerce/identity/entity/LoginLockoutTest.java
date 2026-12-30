package org.opencommerce.identity.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.opencommerce.identity.LockoutScope;

class LoginLockoutTest {

    private static final Instant START = Instant.parse("2026-12-23T12:00:00Z");

    @ParameterizedTest
    @EnumSource(LockoutScope.class)
    void locksAtTheLimitAndDoublesUpToOneHour(LockoutScope scope) {
        LoginLockout loginLockout = new LoginLockout(scope, "key", START);
        for (int attempt = 1; attempt < scope.getMaxFailures(); attempt++) {
            loginLockout.registerAttempt(START);
            assertThat(loginLockout.isLocked(START)).isFalse();
        }

        Instant now = START;
        for (int minutes : new int[] {1, 2, 4, 8, 16, 32, 60, 60}) {
            loginLockout.registerAttempt(now);
            assertThat(loginLockout.getLockedUntil()).isEqualTo(now.plus(Duration.ofMinutes(minutes)));
            assertThat(loginLockout.isLocked(loginLockout.getLockedUntil().minusNanos(1))).isTrue();
            assertThat(loginLockout.isLocked(loginLockout.getLockedUntil())).isFalse();
            now = loginLockout.getLockedUntil();
        }
        for (int attempt = 0; attempt < 200; attempt++) {
            loginLockout.registerAttempt(now);
            assertThat(loginLockout.getLockedUntil()).isEqualTo(now.plus(Duration.ofHours(1)));
            now = loginLockout.getLockedUntil();
        }
    }

    @ParameterizedTest
    @EnumSource(LockoutScope.class)
    void countExpiresOneWindowAfterItsStart(LockoutScope scope) {
        LoginLockout stillCounting = lockoutWithAttempts(scope, 3);
        stillCounting.registerAttempt(START.plus(scope.getWindow()).minusSeconds(1));
        assertThat(stillCounting.getFailedAttempts()).isEqualTo(4);

        LoginLockout expired = lockoutWithAttempts(scope, 3);
        expired.registerAttempt(START.plus(scope.getWindow()));
        assertThat(expired.getFailedAttempts()).isEqualTo(1);
        assertThat(expired.getWindowStartedAt()).isEqualTo(START.plus(scope.getWindow()));
    }

    @ParameterizedTest
    @EnumSource(LockoutScope.class)
    void countExpiresOneWindowAfterTheLockEnds(LockoutScope scope) {
        LoginLockout stillCounting = lockoutWithAttempts(scope, scope.getMaxFailures());
        Instant lockEnd = stillCounting.getLockedUntil();
        stillCounting.registerAttempt(lockEnd.plus(scope.getWindow()).minusSeconds(1));
        assertThat(stillCounting.getFailedAttempts()).isEqualTo(scope.getMaxFailures() + 1);

        LoginLockout expired = lockoutWithAttempts(scope, scope.getMaxFailures());
        expired.registerAttempt(lockEnd.plus(scope.getWindow()));
        assertThat(expired.getFailedAttempts()).isEqualTo(1);
        assertThat(expired.getLockedUntil()).isNull();
    }

    @Test
    void undoTakesBackOneAttemptAndItsLock() {
        LoginLockout loginLockout = lockoutWithAttempts(LockoutScope.ADMIN_IP, 20);

        loginLockout.undoAttempt();

        assertThat(loginLockout.getFailedAttempts()).isEqualTo(19);
        assertThat(loginLockout.getLockedUntil()).isNull();
    }

    @Test
    void undoNeverGoesBelowZero() {
        LoginLockout loginLockout = new LoginLockout(LockoutScope.ADMIN_IP, "key", START);

        loginLockout.undoAttempt();

        assertThat(loginLockout.getFailedAttempts()).isZero();
    }

    @Test
    void undoAfterAnEndedLockDoesNotExpireTheCountEarly() {
        LoginLockout loginLockout = lockoutWithAttempts(LockoutScope.ADMIN_IP, 20);
        Instant now = loginLockout.getLockedUntil();
        for (int attempt = 0; attempt < 6; attempt++) {
            loginLockout.registerAttempt(now);
            now = loginLockout.getLockedUntil();
        }
        assertThat(now).isAfter(START.plus(Duration.ofHours(1)));

        loginLockout.registerAttempt(now);
        loginLockout.undoAttempt();
        loginLockout.registerAttempt(now.plusSeconds(1));

        assertThat(loginLockout.getFailedAttempts()).isEqualTo(27);
    }

    @Test
    void clearForgetsFailuresAndLock() {
        LoginLockout loginLockout = lockoutWithAttempts(LockoutScope.ADMIN_EMAIL, 5);

        loginLockout.clear();

        assertThat(loginLockout.getFailedAttempts()).isZero();
        assertThat(loginLockout.isLocked(START)).isFalse();
    }

    private static LoginLockout lockoutWithAttempts(LockoutScope scope, int attempts) {
        LoginLockout loginLockout = new LoginLockout(scope, "key", START);
        for (int attempt = 0; attempt < attempts; attempt++) {
            loginLockout.registerAttempt(START);
        }
        return loginLockout;
    }
}
