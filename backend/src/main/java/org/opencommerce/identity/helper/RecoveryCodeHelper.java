package org.opencommerce.identity.helper;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Generates, Argon2id-hashes, and consumes single-use 2FA recovery codes (80 bits of entropy each). */
public final class RecoveryCodeHelper {

    public static final int DEFAULT_COUNT = 8;
    private static final int GROUPS = 4;
    private static final int GROUP_LENGTH = 4;
    private static final int TOTAL_LENGTH = GROUPS * GROUP_LENGTH;
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private RecoveryCodeHelper() {
    }

    public record StoredRecoveryCode(String hash, @JsonProperty("used_at") Instant usedAt) {
    }

    public record GeneratedCodes(List<String> plaintextCodes, List<StoredRecoveryCode> storedCodes) {
    }

    public record ConsumeResult(List<StoredRecoveryCode> updatedCodes, int remainingCount) {
    }

    public static GeneratedCodes generateBatch(PasswordEncoder passwordEncoder) {
        return generateBatch(DEFAULT_COUNT, passwordEncoder);
    }

    public static GeneratedCodes generateBatch(int count, PasswordEncoder passwordEncoder) {
        List<String> plaintext = new ArrayList<>(count);
        List<StoredRecoveryCode> stored = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String code = generateFormattedCode();
            plaintext.add(code);
            stored.add(new StoredRecoveryCode(passwordEncoder.encode(normalizeCode(code)), null));
        }
        return new GeneratedCodes(List.copyOf(plaintext), List.copyOf(stored));
    }

    public static Optional<ConsumeResult> consumeCode(List<StoredRecoveryCode> storedCodes, String submittedCode,
            Instant usedAt, PasswordEncoder passwordEncoder) {
        if (storedCodes == null || storedCodes.isEmpty()) {
            return Optional.empty();
        }
        String normalized = normalizeCode(submittedCode);
        if (normalized.length() != TOTAL_LENGTH) {
            return Optional.empty();
        }
        int matchedIndex = -1;
        for (int i = 0; i < storedCodes.size(); i++) {
            StoredRecoveryCode entry = storedCodes.get(i);
            if (entry.usedAt() == null && entry.hash() != null
                    && passwordEncoder.matches(normalized, entry.hash()) && matchedIndex < 0) {
                matchedIndex = i;
            }
        }
        if (matchedIndex < 0) {
            return Optional.empty();
        }
        List<StoredRecoveryCode> updated = new ArrayList<>(storedCodes.size());
        int remaining = 0;
        for (int i = 0; i < storedCodes.size(); i++) {
            StoredRecoveryCode entry = storedCodes.get(i);
            if (i == matchedIndex) {
                updated.add(new StoredRecoveryCode(entry.hash(), usedAt));
            } else {
                updated.add(entry);
                if (entry.usedAt() == null) {
                    remaining++;
                }
            }
        }
        return Optional.of(new ConsumeResult(List.copyOf(updated), remaining));
    }

    private static String generateFormattedCode() {
        StringBuilder code = new StringBuilder(TOTAL_LENGTH + GROUPS - 1);
        for (int g = 0; g < GROUPS; g++) {
            if (g > 0) {
                code.append('-');
            }
            for (int i = 0; i < GROUP_LENGTH; i++) {
                code.append(ALPHABET.charAt(SECURE_RANDOM.nextInt(ALPHABET.length())));
            }
        }
        return code.toString();
    }

    static String normalizeCode(String rawCode) {
        if (rawCode == null) {
            return "";
        }
        return rawCode.replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT);
    }
}
