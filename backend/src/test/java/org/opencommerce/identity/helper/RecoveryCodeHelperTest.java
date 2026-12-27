package org.opencommerce.identity.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.helper.RecoveryCodeHelper.ConsumeResult;
import org.opencommerce.identity.helper.RecoveryCodeHelper.GeneratedCodes;

class RecoveryCodeHelperTest {

    @Test
    void generatesEightFormattedPlaintextCodesWithSaltedHashes() {
        GeneratedCodes batch = RecoveryCodeHelper.generateBatch();

        assertThat(batch.plaintextCodes()).hasSize(8);
        assertThat(batch.storedCodes()).hasSize(8);
        assertThat(batch.plaintextCodes())
                .allSatisfy(code -> assertThat(code).matches("^[A-Z2-9]{5}-[A-Z2-9]{5}$"));
        assertThat(batch.storedCodes())
                .allSatisfy(entry -> {
                    assertThat(entry.hash()).startsWith("sha256$");
                    assertThat(entry.usedAt()).isNull();
                });
        for (int i = 0; i < batch.plaintextCodes().size(); i++) {
            assertThat(batch.storedCodes().get(i).hash()).doesNotContain(batch.plaintextCodes().get(i));
        }
    }

    @Test
    void consumesMatchingCodeOnceIgnoringCaseAndHyphens() {
        GeneratedCodes batch = RecoveryCodeHelper.generateBatch();
        String firstCode = batch.plaintextCodes().getFirst();
        String normalizedInput = " " + firstCode.toLowerCase().replace("-", " ") + " ";
        Instant usedAt = Instant.parse("2026-12-26T21:00:00Z");

        ConsumeResult firstUse = RecoveryCodeHelper.consumeCode(batch.storedCodes(), normalizedInput, usedAt)
                .orElseThrow();
        assertThat(firstUse.remainingCount()).isEqualTo(7);
        assertThat(firstUse.updatedCodes().getFirst().usedAt()).isEqualTo(usedAt);

        assertThat(RecoveryCodeHelper.consumeCode(firstUse.updatedCodes(), firstCode, usedAt.plusSeconds(10)))
                .isEmpty();
        assertThat(RecoveryCodeHelper.consumeCode(batch.storedCodes(), "WRONG-CODE1", usedAt)).isEmpty();
    }
}
