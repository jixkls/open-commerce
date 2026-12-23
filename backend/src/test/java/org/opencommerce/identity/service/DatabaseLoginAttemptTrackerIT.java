package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.repository.LoginLockoutRepository;
import org.opencommerce.shared.error.TooManyAttemptsException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Import(TestcontainersConfiguration.class)
class DatabaseLoginAttemptTrackerIT {

    private static final String EMAIL = "tracked@example.com";

    @Autowired
    LoginAttemptTracker loginAttemptTracker;

    @Autowired
    LoginLockoutRepository loginLockoutRepository;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    @AfterEach
    void cleanLockouts() {
        jdbc.sql("DELETE FROM login_lockout").update();
    }

    @Test
    void concurrentAttemptsOnANewKeyAcceptOnlyTheLimit() throws Exception {
        int requests = 30;
        CountDownLatch ready = new CountDownLatch(requests);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> accepted = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
            for (int request = 0; request < requests; request++) {
                accepted.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
                        return true;
                    } catch (TooManyAttemptsException locked) {
                        return false;
                    }
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
        }

        int acceptedCount = 0;
        for (Future<Boolean> result : accepted) {
            // get() rethrows any unexpected exception of the thread.
            acceptedCount += result.get() ? 1 : 0;
        }
        assertThat(acceptedCount).isEqualTo(5);
        assertThat(failedAttempts(EMAIL)).isEqualTo(5);
    }

    @Test
    void refusedAttemptReportsTheRemainingLockAndDoesNotExtendIt() {
        for (int attempt = 0; attempt < 5; attempt++) {
            loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
        }
        String lockedUntil = lockedUntil(EMAIL);

        assertThatThrownBy(() -> loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL))
                .isInstanceOfSatisfying(TooManyAttemptsException.class, exception -> assertThat(
                        exception.getRetryAfter()).isPositive().isLessThanOrEqualTo(Duration.ofMinutes(1)));
        assertThat(lockedUntil(EMAIL)).isEqualTo(lockedUntil);
        assertThat(failedAttempts(EMAIL)).isEqualTo(5);
    }

    @Test
    void clearAndUndoUpdateTheStoredCount() {
        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);

        loginAttemptTracker.undoAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
        assertThat(failedAttempts(EMAIL)).isEqualTo(1);

        loginAttemptTracker.clear(LockoutScope.ADMIN_EMAIL, EMAIL);
        assertThat(failedAttempts(EMAIL)).isZero();
    }

    @Test
    void keyLongerThanTheColumnIsTruncated() {
        String longKey = "a".repeat(120);

        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, longKey);
        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, longKey);

        assertThat(failedAttempts("a".repeat(100))).isEqualTo(2);
    }

    @Test
    void purgeRemovesOnlyOldRows() {
        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, "old@example.com");
        loginAttemptTracker.registerAttempt(LockoutScope.ADMIN_EMAIL, EMAIL);
        jdbc.sql("UPDATE login_lockout SET updated_at = :updatedAt WHERE scope_key = 'old@example.com'")
                .param("updatedAt", Instant.now().minus(Duration.ofDays(3)).atOffset(ZoneOffset.UTC))
                .update();

        long deleted = loginLockoutRepository.deleteUpdatedBefore(Instant.now().minus(Duration.ofDays(2)));

        assertThat(deleted).isEqualTo(1);
        assertThat(jdbc.sql("SELECT scope_key FROM login_lockout").query(String.class).list()).containsExactly(EMAIL);
    }

    @Test
    void databaseRejectsDuplicatesNegativeCountsAndUnknownScopes() {
        insert("ADMIN_EMAIL", EMAIL, 0);
        insert("ADMIN_IP", EMAIL, 0);

        assertThatThrownBy(() -> insert("ADMIN_EMAIL", EMAIL, 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("login_lockout_scope_uk");
        assertThatThrownBy(() -> insert("ADMIN_EMAIL", "other@example.com", -1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("login_lockout_failed_attempts_ck");
        assertThatThrownBy(() -> insert("CUSTOMER", "other@example.com", 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("login_lockout_scope_type_ck");
    }

    private void insert(String scopeType, String scopeKey, int failedAttempts) {
        jdbc.sql("""
                        INSERT INTO login_lockout (id, created_at, updated_at, version, scope_type, scope_key,
                                                   failed_attempts, window_started_at)
                        VALUES (gen_random_uuid(), now(), now(), 0, :scopeType, :scopeKey, :failedAttempts, now())
                        """)
                .param("scopeType", scopeType)
                .param("scopeKey", scopeKey)
                .param("failedAttempts", failedAttempts)
                .update();
    }

    private int failedAttempts(String scopeKey) {
        return jdbc.sql("SELECT failed_attempts FROM login_lockout WHERE scope_key = :scopeKey")
                .param("scopeKey", scopeKey).query(Integer.class).single();
    }

    private String lockedUntil(String scopeKey) {
        return jdbc.sql("SELECT locked_until::text FROM login_lockout WHERE scope_key = :scopeKey")
                .param("scopeKey", scopeKey).query(String.class).single();
    }
}
