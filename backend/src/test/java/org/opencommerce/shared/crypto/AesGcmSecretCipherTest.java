package org.opencommerce.shared.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.StandardEnvironment;

class AesGcmSecretCipherTest {

    private static final byte[] TEST_KEY = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
    private static final String TEST_KEY_BASE64 = Base64.getEncoder().encodeToString(TEST_KEY);

    private final SecretCipher cipher = new AesGcmSecretCipher(TEST_KEY);

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withInitializer(context -> context.getEnvironment().getPropertySources()
                    .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class,
                    ValidationAutoConfiguration.class))
            .withUserConfiguration(CipherConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(EncryptionProperties.class)
    @Import(AesGcmSecretCipher.class)
    static class CipherConfig {
    }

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

    @Test
    void rejectsInvalidBase64Key() {
        EncryptionProperties props = new EncryptionProperties("not-valid-base64!!!");

        assertThatThrownBy(() -> new AesGcmSecretCipher(props))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void decryptRejectsInvalidBase64() {
        assertThatThrownBy(() -> cipher.decrypt("not-valid-base64!!!"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void decryptRejectsTooShortPayload() {
        String boundaryPayload = Base64.getEncoder().encodeToString(new byte[28]);
        String tinyPayload = Base64.getEncoder().encodeToString(new byte[5]);

        assertThatThrownBy(() -> cipher.decrypt(boundaryPayload))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cipher.decrypt(tinyPayload))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failsStartupWhenKeyMissingOutsideDevProfile() {
        contextRunner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasStackTraceContaining("opencommerce.security.encryption-key must be valid Base64");
        });
    }

    @Test
    void failsStartupWhenKeyIsInvalidBase64() {
        contextRunner
                .withPropertyValues("opencommerce.security.encryption-key=not-valid-base64!!!")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });
    }

    @Test
    void startsCleanlyWithValidBase64Key() {
        contextRunner
                .withPropertyValues("opencommerce.security.encryption-key=" + TEST_KEY_BASE64)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(SecretCipher.class);
                });
    }
}
