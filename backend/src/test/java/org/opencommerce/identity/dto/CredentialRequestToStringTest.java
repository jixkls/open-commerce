package org.opencommerce.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CredentialRequestToStringTest {

    @Test
    void loginRequestRedactsThePassword() {
        AdminLoginRequest request = new AdminLoginRequest("admin@example.com", "correct-horse-battery");

        assertThat(request.toString()).isEqualTo("AdminLoginRequest[email=admin@example.com, password=***]");
    }

    @Test
    void twoFactorCodeRequestRedactsTheCode() {
        TwoFactorCodeRequest request = new TwoFactorCodeRequest("123456");

        assertThat(request.toString()).isEqualTo("TwoFactorCodeRequest[code=***]");
    }
}
