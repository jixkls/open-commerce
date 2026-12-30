package org.opencommerce.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminLoginRequest(
        @NotBlank @Email @Size(max = 100) String email,
        @NotBlank @Size(max = 200) String password) {

    public AdminLoginRequest {
        email = email == null ? null : email.strip();
    }

    @Override
    public String toString() {
        return "AdminLoginRequest[email=" + email + ", password=***]";
    }
}
