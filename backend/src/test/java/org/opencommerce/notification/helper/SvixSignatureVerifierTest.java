package org.opencommerce.notification.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SvixSignatureVerifierTest {

    private static final String SECRET = "whsec_plJ3nmyCDGBKInavdOK15jsl";
    private static final String MESSAGE_ID = "msg_loFOjxBNrRLzqYUf";
    private static final String TIMESTAMP = "1731705121";
    private static final String BODY = "{\"event_type\":\"ping\",\"data\":{\"success\":true}}";
    private static final String CORRECT_SIGNATURE = "rAvfW3dJ/X/qxhsaXPOyyCGmRKsaKWcsNccKXlIktD0=";
    private static final Instant TIMESTAMP_INSTANT = Instant.ofEpochSecond(1731705121);

    @Test
    void acceptsOfficialSvixTestVector() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, "v1," + CORRECT_SIGNATURE, BODY,
                TIMESTAMP_INSTANT)).isTrue();
    }

    @Test
    void acceptsWhenAnyOfSeveralSignaturesMatches() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, "v1,AAAA v1," + CORRECT_SIGNATURE,
                BODY, TIMESTAMP_INSTANT)).isTrue();
    }

    @Test
    void rejectsWrongSignature() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, "v1,AAAA", BODY, TIMESTAMP_INSTANT))
                .isFalse();
    }

    @Test
    void rejectsTamperedBody() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, "v1," + CORRECT_SIGNATURE,
                BODY + " ", TIMESTAMP_INSTANT)).isFalse();
    }

    @Test
    void ignoresNonV1Signatures() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, "v2," + CORRECT_SIGNATURE, BODY,
                TIMESTAMP_INSTANT)).isFalse();
    }

    @Test
    void rejectsTimestampOlderThanFiveMinutes() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, "v1," + CORRECT_SIGNATURE, BODY,
                TIMESTAMP_INSTANT.plusSeconds(301))).isFalse();
    }

    @Test
    void rejectsTimestampTooFarInFuture() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, "v1," + CORRECT_SIGNATURE, BODY,
                TIMESTAMP_INSTANT.minusSeconds(301))).isFalse();
    }

    @Test
    void rejectsMissingHeaderOrBlankSecret() {
        String signature = "v1," + CORRECT_SIGNATURE;
        assertThat(SvixSignatureVerifier.isValid(SECRET, null, TIMESTAMP, signature, BODY, TIMESTAMP_INSTANT))
                .isFalse();
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, null, signature, BODY, TIMESTAMP_INSTANT))
                .isFalse();
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, TIMESTAMP, null, BODY, TIMESTAMP_INSTANT))
                .isFalse();
        assertThat(SvixSignatureVerifier.isValid("", MESSAGE_ID, TIMESTAMP, signature, BODY, TIMESTAMP_INSTANT))
                .isFalse();
        assertThat(SvixSignatureVerifier.isValid(null, MESSAGE_ID, TIMESTAMP, signature, BODY, TIMESTAMP_INSTANT))
                .isFalse();
    }

    @Test
    void rejectsNonNumericTimestamp() {
        assertThat(SvixSignatureVerifier.isValid(SECRET, MESSAGE_ID, "abc", "v1," + CORRECT_SIGNATURE, BODY,
                TIMESTAMP_INSTANT)).isFalse();
    }
}
