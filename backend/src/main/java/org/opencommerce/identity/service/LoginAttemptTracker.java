package org.opencommerce.identity.service;

import org.opencommerce.identity.LockoutScope;
import org.opencommerce.shared.error.TooManyAttemptsException;

/** Counts login attempts and locks out who fails too much. */
public interface LoginAttemptTracker {

    /**
     * Counts an attempt, as a failure until {@link #clear} or {@link #undoAttempt} says otherwise.
     *
     * @throws TooManyAttemptsException when locked; the attempt is then not counted
     */
    void registerAttempt(LockoutScope scope, String scopeKey);

    /** Forgets every failure. */
    void clear(LockoutScope scope, String scopeKey);

    /** Takes back one registered attempt that turned out not to be a failure. */
    void undoAttempt(LockoutScope scope, String scopeKey);
}
