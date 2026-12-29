package org.opencommerce.notification.helper;

/**
 * Builds the idempotency keys of resent e-mails. The original counts as attempt 1, so the first
 * resend is {@code :resend:2}.
 */
public final class ResendKeys {

    private static final String RESEND_MARKER = ":resend:";

    private ResendKeys() {
    }

    public static String baseKeyOf(String idempotencyKey) {
        int markerIndex = idempotencyKey.lastIndexOf(RESEND_MARKER);
        return markerIndex < 0 ? idempotencyKey : idempotencyKey.substring(0, markerIndex);
    }

    public static String resendKey(String baseKey, long existingResendCount) {
        return baseKey + RESEND_MARKER + (existingResendCount + 2);
    }

    public static String resendKeyPrefix(String baseKey) {
        return baseKey + RESEND_MARKER;
    }
}
