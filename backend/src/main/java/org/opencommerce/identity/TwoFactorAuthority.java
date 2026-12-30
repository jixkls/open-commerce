package org.opencommerce.identity;

/** Authorities granted to a pre-2FA session before the admin completes the second factor. */
public final class TwoFactorAuthority {

    public static final String ENROLLMENT = "FACTOR_2FA_ENROLLMENT";
    public static final String VERIFICATION = "FACTOR_2FA_VERIFICATION";

    private TwoFactorAuthority() {
    }
}
