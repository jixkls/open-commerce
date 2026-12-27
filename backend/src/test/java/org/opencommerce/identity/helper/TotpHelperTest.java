package org.opencommerce.identity.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class TotpHelperTest {

    // RFC 6238 Appendix B SHA-1 test seed ("12345678901234567890").
    private static final String RFC_SECRET = TotpHelper.encodeBase32(
            "12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test
    void matchesRfc6238TestVectors() {
        assertThat(TotpHelper.generateCode(RFC_SECRET, 59L / 30L)).isEqualTo("287082");
        assertThat(TotpHelper.generateCode(RFC_SECRET, 1111111109L / 30L)).isEqualTo("081804");
        assertThat(TotpHelper.generateCode(RFC_SECRET, 1234567890L / 30L)).isEqualTo("005924");
    }

    @Test
    void generatesValidBase32Secrets() {
        String secret = TotpHelper.generateSecret();

        assertThat(secret).hasSize(32).matches("^[A-Z2-7]+$");
        assertThat(TotpHelper.decodeBase32(secret)).hasSize(TotpHelper.SECRET_BYTES);
    }

    @Test
    void acceptsCurrentAndAdjacentStepsAndRejectsExpiredOrInvalidCodes() {
        String secret = TotpHelper.generateSecret();
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        long step = TotpHelper.timeStep(now);

        assertThat(TotpHelper.verifyCode(secret, TotpHelper.generateCode(secret, step), now, null))
                .isEqualTo(OptionalLong.of(step));
        assertThat(TotpHelper.verifyCode(secret, TotpHelper.generateCode(secret, step - 1), now, null))
                .isEqualTo(OptionalLong.of(step - 1));
        assertThat(TotpHelper.verifyCode(secret, TotpHelper.generateCode(secret, step + 1), now, null))
                .isEqualTo(OptionalLong.of(step + 1));

        assertThat(TotpHelper.verifyCode(secret, TotpHelper.generateCode(secret, step - 2), now, null)).isEmpty();
        assertThat(TotpHelper.verifyCode(secret, TotpHelper.generateCode(secret, step + 2), now, null)).isEmpty();
        assertThat(TotpHelper.verifyCode(secret, "abcdef", now, null)).isEmpty();
        assertThat(TotpHelper.verifyCode(secret, "12345", now, null)).isEmpty();
    }

    @Test
    void rejectsReplayAtOrBeforeLastUsedStep() {
        String secret = TotpHelper.generateSecret();
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        long step = TotpHelper.timeStep(now);
        String currentCode = TotpHelper.generateCode(secret, step);
        String nextCode = TotpHelper.generateCode(secret, step + 1);

        assertThat(TotpHelper.verifyCode(secret, currentCode, now, step)).isEmpty();
        assertThat(TotpHelper.verifyCode(secret, TotpHelper.generateCode(secret, step - 1), now, step)).isEmpty();
        assertThat(TotpHelper.verifyCode(secret, nextCode, now, step)).isEqualTo(OptionalLong.of(step + 1));
    }

    @Test
    void buildsStandardOtpAuthUriWithPercentEncoding() {
        String uri = TotpHelper.buildOtpAuthUri("Minha Loja", "admin@example.com", "JBSWY3DPEHPK3PXP");

        assertThat(uri).isEqualTo(
                "otpauth://totp/Minha%20Loja:admin%40example.com"
                        + "?secret=JBSWY3DPEHPK3PXP&issuer=Minha%20Loja&algorithm=SHA1&digits=6&period=30");
    }

    @Test
    void rejectsInvalidBase32Input() {
        assertThatThrownBy(() -> TotpHelper.decodeBase32("INVALID!"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TotpHelper.decodeBase32(""))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
