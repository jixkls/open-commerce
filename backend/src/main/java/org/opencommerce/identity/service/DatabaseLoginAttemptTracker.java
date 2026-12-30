package org.opencommerce.identity.service;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Consumer;
import org.opencommerce.identity.LockoutScope;
import org.opencommerce.identity.entity.LoginLockout;
import org.opencommerce.identity.repository.LoginLockoutRepository;
import org.opencommerce.shared.error.TooManyAttemptsException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class DatabaseLoginAttemptTracker implements LoginAttemptTracker {

    private final LoginLockoutRepository loginLockoutRepository;
    private final TransactionTemplate transactionTemplate;

    public DatabaseLoginAttemptTracker(LoginLockoutRepository loginLockoutRepository,
            PlatformTransactionManager transactionManager) {
        this.loginLockoutRepository = loginLockoutRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void registerAttempt(LockoutScope scope, String scopeKey) {
        // Counted before the password check, so that parallel requests cannot get more guesses than the limit.
        String storedKey = storedKey(scopeKey);
        try {
            countAttempt(scope, storedKey);
        } catch (DataIntegrityViolationException concurrentInsert) {
            // Another first attempt inserted the row; a new transaction can now lock it.
            countAttempt(scope, storedKey);
        }
    }

    @Override
    public void clear(LockoutScope scope, String scopeKey) {
        update(scope, scopeKey, LoginLockout::clear);
    }

    @Override
    public void undoAttempt(LockoutScope scope, String scopeKey) {
        update(scope, scopeKey, LoginLockout::undoAttempt);
    }

    private void countAttempt(LockoutScope scope, String storedKey) {
        transactionTemplate.executeWithoutResult(status -> {
            LoginLockout loginLockout = loginLockoutRepository.findByScopeTypeAndScopeKey(scope, storedKey)
                    .orElseGet(() -> new LoginLockout(scope, storedKey, Instant.now()));
            // Read after the row lock: waiting for it must not leave a stale time.
            Instant now = Instant.now();
            if (loginLockout.isLocked(now)) {
                throw new TooManyAttemptsException(Duration.between(now, loginLockout.getLockedUntil()));
            }
            loginLockout.registerAttempt(now);
            loginLockoutRepository.saveAndFlush(loginLockout);
        });
    }

    private void update(LockoutScope scope, String scopeKey, Consumer<LoginLockout> change) {
        transactionTemplate.executeWithoutResult(status ->
                loginLockoutRepository.findByScopeTypeAndScopeKey(scope, storedKey(scopeKey)).ifPresent(change));
    }

    // Lower-casing can lengthen a valid e-mail (U+0130 becomes two characters) past the column size.
    private static String storedKey(String scopeKey) {
        if (scopeKey.codePointCount(0, scopeKey.length()) <= LoginLockout.MAX_SCOPE_KEY_LENGTH) {
            return scopeKey;
        }
        return scopeKey.substring(0, scopeKey.offsetByCodePoints(0, LoginLockout.MAX_SCOPE_KEY_LENGTH));
    }
}
