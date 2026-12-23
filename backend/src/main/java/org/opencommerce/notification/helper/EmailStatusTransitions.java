package org.opencommerce.notification.helper;

import org.opencommerce.notification.dto.EmailStatus;

/**
 * The e-mail status never goes back: QUEUED < SENT < DELIVERED < (BOUNCED | COMPLAINED | FAILED).
 */
public final class EmailStatusTransitions {

    private EmailStatusTransitions() {
    }

    public static boolean canMove(EmailStatus current, EmailStatus next) {
        return position(next) > position(current);
    }

    private static int position(EmailStatus status) {
        return switch (status) {
            case QUEUED -> 0;
            case SENT -> 1;
            case DELIVERED -> 2;
            case BOUNCED, COMPLAINED, FAILED -> 3;
        };
    }
}
