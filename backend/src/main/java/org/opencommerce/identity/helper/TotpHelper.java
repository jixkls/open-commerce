package org.opencommerce.identity.helper;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Pure RFC 6238 / RFC 4226 TOTP helper (HMAC-SHA1, 6 digits, 30s period, ±1 step skew). */
public final class TotpHelper {

    public static final int SECRET_BYTES = 20;
    public static final int DIGITS = 6;
    public static final long PERIOD_SECONDS = 30L;
    public static final int ALLOWED_SKEW_STEPS = 1;

    private static final String HMAC_ALGORITHM = "HmacSHA1";
    private static final int MODULUS = 1_000_000;
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int[] BASE32_DECODE = buildDecodeTable();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private TotpHelper() {
    }

    public static String generateSecret() {
        byte[] raw = new byte[SECRET_BYTES];
        SECURE_RANDOM.nextBytes(raw);
        return encodeBase32(raw);
    }

    public static long timeStep(Instant instant) {
        return Math.floorDiv(instant.getEpochSecond(), PERIOD_SECONDS);
    }

    public static String generateCode(String base32Secret, long step) {
        byte[] key = decodeBase32(base32Secret);
        byte[] counter = ByteBuffer.allocate(Long.BYTES).putLong(step).array();
        byte[] hash = hmacSha1(key, counter);
        int offset = hash[hash.length - 1] & 0x0F;
        int binary = ((hash[offset] & 0x7F) << 24)
                | ((hash[offset + 1] & 0xFF) << 16)
                | ((hash[offset + 2] & 0xFF) << 8)
                | (hash[offset + 3] & 0xFF);
        int otp = binary % MODULUS;
        return String.format(Locale.ROOT, "%06d", otp);
    }

    /**
     * Verifies a submitted 6-digit TOTP code against the current step ±1, rejecting replay steps
     * {@code <= lastUsedStep}. Returns the matched time step when valid.
     */
    public static OptionalLong verifyCode(String base32Secret, String submittedCode, Instant now, Long lastUsedStep) {
        String normalized = normalizeCode(submittedCode);
        if (normalized == null) {
            return OptionalLong.empty();
        }
        byte[] submittedBytes = normalized.getBytes(StandardCharsets.US_ASCII);
        long currentStep = timeStep(now);
        OptionalLong matched = OptionalLong.empty();
        for (int delta = -ALLOWED_SKEW_STEPS; delta <= ALLOWED_SKEW_STEPS; delta++) {
            long candidateStep = currentStep + delta;
            if (candidateStep < 0) {
                continue;
            }
            byte[] expectedBytes = generateCode(base32Secret, candidateStep).getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(expectedBytes, submittedBytes) && matched.isEmpty()) {
                if (lastUsedStep == null || candidateStep > lastUsedStep) {
                    matched = OptionalLong.of(candidateStep);
                }
            }
        }
        return matched;
    }

    public static String buildOtpAuthUri(String issuer, String accountEmail, String base32Secret) {
        String cleanIssuer = issuer == null || issuer.isBlank() ? "open-commerce" : issuer.trim();
        String label = percentEncode(cleanIssuer) + ":" + percentEncode(accountEmail);
        return "otpauth://totp/" + label
                + "?secret=" + percentEncode(base32Secret)
                + "&issuer=" + percentEncode(cleanIssuer)
                + "&algorithm=SHA1"
                + "&digits=" + DIGITS
                + "&period=" + PERIOD_SECONDS;
    }

    static String encodeBase32(byte[] data) {
        StringBuilder result = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte value : data) {
            buffer = (buffer << 8) | (value & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                result.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            result.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return result.toString();
    }

    static byte[] decodeBase32(String encoded) {
        String cleaned = encoded.replaceAll("[\\s=-]", "").toUpperCase(Locale.ROOT);
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("TOTP secret must not be empty");
        }
        int maxBytes = (cleaned.length() * 5) / 8;
        byte[] output = new byte[maxBytes];
        int buffer = 0;
        int bitsLeft = 0;
        int index = 0;
        for (int i = 0; i < cleaned.length(); i++) {
            char ch = cleaned.charAt(i);
            int val = ch < BASE32_DECODE.length ? BASE32_DECODE[ch] : -1;
            if (val < 0) {
                throw new IllegalArgumentException("Invalid Base32 character in TOTP secret");
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output[index++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return Arrays.copyOf(output, index);
    }

    private static String normalizeCode(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\s+", "");
        if (digits.length() != DIGITS) {
            return null;
        }
        for (int i = 0; i < digits.length(); i++) {
            char ch = digits.charAt(i);
            if (ch < '0' || ch > '9') {
                return null;
            }
        }
        return digits;
    }

    private static byte[] hmacSha1(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            return mac.doFinal(data);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA1 for TOTP", ex);
        }
    }

    /** RFC 3986 percent-encoding (spaces become %20, not +). */
    private static String percentEncode(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        StringBuilder encoded = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            int ch = b & 0xFF;
            if ((ch >= 'A' && ch <= 'Z')
                    || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                encoded.append((char) ch);
            } else {
                encoded.append(String.format(Locale.ROOT, "%%%02X", ch));
            }
        }
        return encoded.toString();
    }

    private static int[] buildDecodeTable() {
        int[] table = new int[128];
        Arrays.fill(table, -1);
        for (int i = 0; i < BASE32_ALPHABET.length(); i++) {
            table[BASE32_ALPHABET.charAt(i)] = i;
        }
        return table;
    }
}
