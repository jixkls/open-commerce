package org.opencommerce.identity.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.helper.RecoveryCodeHelper.ConsumeResult;
import org.opencommerce.identity.helper.RecoveryCodeHelper.GeneratedCodes;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class RecoveryCodeHelperTest {

    private final PasswordEncoder passwordEncoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    @Test
    void generatesEightFormattedPlaintextCodesWithArgon2idHashes() {
        GeneratedCodes batch = RecoveryCodeHelper.generateBatch(passwordEncoder);

        assertThat(batch.plaintextCodes()).hasSize(8);
        assertThat(batch.storedCodes()).hasSize(8);
        assertThat(batch.plaintextCodes())
                .allSatisfy(code -> assertThat(code).matches("^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$"));
        assertThat(batch.storedCodes())
                .allSatisfy(entry -> {
                    assertThat(entry.hash()).startsWith("$argon2id$");
                    assertThat(entry.usedAt()).isNull();
                });
        for (int i = 0; i < batch.plaintextCodes().size(); i++) {
            assertThat(batch.storedCodes().get(i).hash()).doesNotContain(batch.plaintextCodes().get(i));
        }
    }

    @Test
    void consumesMatchingCodeOnceIgnoringCaseAndHyphens() {
        GeneratedCodes batch = RecoveryCodeHelper.generateBatch(passwordEncoder);
        String firstCode = batch.plaintextCodes().getFirst();
        String normalizedInput = " " + firstCode.toLowerCase().replace("-", " ") + " ";
        Instant usedAt = Instant.parse("2026-12-26T21:00:00Z");

        ConsumeResult firstUse = RecoveryCodeHelper
                .consumeCode(batch.storedCodes(), normalizedInput, usedAt, passwordEncoder)
                .orElseThrow();
        assertThat(firstUse.remainingCount()).isEqualTo(7);
        assertThat(firstUse.updatedCodes().getFirst().usedAt()).isEqualTo(usedAt);

        assertThat(RecoveryCodeHelper.consumeCode(
                firstUse.updatedCodes(), firstCode, usedAt.plusSeconds(10), passwordEncoder)).isEmpty();
        assertThat(RecoveryCodeHelper.consumeCode(
                batch.storedCodes(), "AAAA-BBBB-CCCC-DDDD", usedAt, passwordEncoder)).isEmpty();
    }
}
