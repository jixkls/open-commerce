package org.opencommerce.shared.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class AesGcmSecretCipherTest {

    private static final byte[] TEST_KEY = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private final SecretCipher cipher = new AesGcmSecretCipher(TEST_KEY);

    @Test
    void roundTrip() {
        String plain = "totp-secret-value-123";

        String encrypted = cipher.encrypt(plain);

        assertThat(encrypted).isNotEqualTo(plain);
        assertThat(cipher.decrypt(encrypted)).isEqualTo(plain);
    }

    @Test
    void sameInputDifferentOutput() {
        String first = cipher.encrypt("same-secret");
        String second = cipher.encrypt("same-secret");

        assertThat(first).isNotEqualTo(second);
        assertThat(cipher.decrypt(first)).isEqualTo("same-secret");
        assertThat(cipher.decrypt(second)).isEqualTo("same-secret");
    }

    @Test
    void tamperedCipherTextFails() {
        String encrypted = cipher.encrypt("sensitive-token");
        byte[] bytes = Base64.getDecoder().decode(encrypted);
        bytes[bytes.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(bytes);

        assertThatThrownBy(() -> cipher.decrypt(tampered))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsInvalidKeyLength() {
        byte[] shortKey = "too-short".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> new AesGcmSecretCipher(shortKey))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
