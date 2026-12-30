package org.opencommerce.notification.helper;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies webhook signatures in the Svix scheme (used by Resend), without the Svix SDK.
 */
public final class SvixSignatureVerifier {

    private static final String SECRET_PREFIX = "whsec_";
    private static final String SIGNATURE_VERSION_PREFIX = "v1,";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Duration TOLERANCE = Duration.ofMinutes(5);

    private SvixSignatureVerifier() {
    }

    public static boolean isValid(String secret, String messageId, String timestampSeconds, String signatureHeader,
            String rawBody, Instant now) {
        if (isBlank(secret) || isBlank(messageId) || isBlank(timestampSeconds) || isBlank(signatureHeader)
                || rawBody == null) {
            return false;
        }
        try {
            Instant timestamp = Instant.ofEpochSecond(Long.parseLong(timestampSeconds.trim()));
            if (Duration.between(timestamp, now).abs().compareTo(TOLERANCE) > 0) {
                return false;
            }
            byte[] expectedSignature = sign(secret, messageId, timestampSeconds, rawBody);
            for (String entry : signatureHeader.trim().split("\\s+")) {
                if (entry.startsWith(SIGNATURE_VERSION_PREFIX)
                        && MessageDigest.isEqual(expectedSignature, decodeSignature(entry))) {
                    return true;
                }
            }
            return false;
        } catch (IllegalArgumentException | ArithmeticException | java.time.DateTimeException
                | GeneralSecurityException exception) {
            return false;
        }
    }

    private static byte[] sign(String secret, String messageId, String timestampSeconds, String rawBody)
            throws GeneralSecurityException {
        String encodedKey = secret.startsWith(SECRET_PREFIX) ? secret.substring(SECRET_PREFIX.length()) : secret;
        byte[] key = Base64.getDecoder().decode(encodedKey);
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
        String signedContent = messageId + "." + timestampSeconds + "." + rawBody;
        return mac.doFinal(signedContent.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] decodeSignature(String entry) {
        try {
            return Base64.getDecoder().decode(entry.substring(SIGNATURE_VERSION_PREFIX.length()));
        } catch (IllegalArgumentException exception) {
            return new byte[0];
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
