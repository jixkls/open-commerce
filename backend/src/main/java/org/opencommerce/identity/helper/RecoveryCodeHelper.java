package org.opencommerce.identity.helper;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Generates, hashes, and consumes single-use 2FA recovery codes (SHA-256 with per-code random salt). */
public final class RecoveryCodeHelper {

    public static final int DEFAULT_COUNT = 8;
    private static final int GROUP_LENGTH = 5;
    private static final int SALT_BYTES = 16;
    private static final String HASH_PREFIX = "sha256$";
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

    public static GeneratedCodes generateBatch() {
        return generateBatch(DEFAULT_COUNT);
    }

    public static GeneratedCodes generateBatch(int count) {
        List<String> plaintext = new ArrayList<>(count);
        List<StoredRecoveryCode> stored = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String code = randomGroup() + "-" + randomGroup();
            plaintext.add(code);
            stored.add(new StoredRecoveryCode(hashCode(code), null));
        }
        return new GeneratedCodes(List.copyOf(plaintext), List.copyOf(stored));
    }

    public static String hashCode(String rawCode) {
        String normalized = normalizeCode(rawCode);
        byte[] salt = new byte[SALT_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        byte[] digest = sha256(salt, normalized);
        return HASH_PREFIX
                + Base64.getEncoder().encodeToString(salt)
                + "$"
                + Base64.getEncoder().encodeToString(digest);
    }

    public static Optional<ConsumeResult> consumeCode(List<StoredRecoveryCode> storedCodes, String submittedCode,
            Instant usedAt) {
        if (storedCodes == null || storedCodes.isEmpty()) {
            return Optional.empty();
        }
        String normalized = normalizeCode(submittedCode);
        if (normalized.length() != GROUP_LENGTH * 2) {
            return Optional.empty();
        }
        int matchedIndex = -1;
        for (int i = 0; i < storedCodes.size(); i++) {
            StoredRecoveryCode entry = storedCodes.get(i);
            if (entry.usedAt() == null && matchesHash(entry.hash(), normalized) && matchedIndex < 0) {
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

    private static boolean matchesHash(String storedHash, String normalizedCode) {
        if (storedHash == null || !storedHash.startsWith(HASH_PREFIX)) {
            return false;
        }
        String rest = storedHash.substring(HASH_PREFIX.length());
        int separator = rest.indexOf('$');
        if (separator <= 0 || separator >= rest.length() - 1) {
            return false;
        }
        byte[] salt;
        byte[] expectedDigest;
        try {
            salt = Base64.getDecoder().decode(rest.substring(0, separator));
            expectedDigest = Base64.getDecoder().decode(rest.substring(separator + 1));
        } catch (IllegalArgumentException ex) {
            return false;
        }
        byte[] actualDigest = sha256(salt, normalizedCode);
        return MessageDigest.isEqual(expectedDigest, actualDigest);
    }

    private static byte[] sha256(byte[] salt, String normalizedCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            return digest.digest(normalizedCode.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private static String randomGroup() {
        StringBuilder group = new StringBuilder(GROUP_LENGTH);
        for (int i = 0; i < GROUP_LENGTH; i++) {
            group.append(ALPHABET.charAt(SECURE_RANDOM.nextInt(ALPHABET.length())));
        }
        return group.toString();
    }

    static String normalizeCode(String rawCode) {
        if (rawCode == null) {
            return "";
        }
        return rawCode.replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT);
    }
}
