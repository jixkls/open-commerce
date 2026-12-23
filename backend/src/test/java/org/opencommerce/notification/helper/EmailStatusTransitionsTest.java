package org.opencommerce.notification.helper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.opencommerce.notification.dto.EmailStatus;

class EmailStatusTransitionsTest {

    @Test
    void movesForward() {
        assertThat(EmailStatusTransitions.canMove(EmailStatus.QUEUED, EmailStatus.SENT)).isTrue();
        assertThat(EmailStatusTransitions.canMove(EmailStatus.SENT, EmailStatus.DELIVERED)).isTrue();
        assertThat(EmailStatusTransitions.canMove(EmailStatus.DELIVERED, EmailStatus.COMPLAINED)).isTrue();
    }

    @Test
    void neverMovesBackwardOrSideways() {
        assertThat(EmailStatusTransitions.canMove(EmailStatus.DELIVERED, EmailStatus.SENT)).isFalse();
        assertThat(EmailStatusTransitions.canMove(EmailStatus.BOUNCED, EmailStatus.COMPLAINED)).isFalse();
        assertThat(EmailStatusTransitions.canMove(EmailStatus.SENT, EmailStatus.SENT)).isFalse();
    }
}
