package org.opencommerce.notification.helper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ResendKeysTest {

    @Test
    void baseKeyOfPlainKeyIsItself() {
        assertThat(ResendKeys.baseKeyOf("order:1:PAID")).isEqualTo("order:1:PAID");
    }

    @Test
    void baseKeyOfResendKeyStripsSuffix() {
        assertThat(ResendKeys.baseKeyOf("order:1:PAID:resend:3")).isEqualTo("order:1:PAID");
    }

    @Test
    void firstResendIsAttemptTwo() {
        assertThat(ResendKeys.resendKey("order:1:PAID", 0)).isEqualTo("order:1:PAID:resend:2");
        assertThat(ResendKeys.resendKey("order:1:PAID", 1)).isEqualTo("order:1:PAID:resend:3");
    }
}
