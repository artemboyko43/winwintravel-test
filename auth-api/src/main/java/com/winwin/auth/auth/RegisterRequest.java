package com.winwin.auth.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record RegisterRequest(
        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid address")
        String email,
        @NotBlank(message = "password is required")
        String password) {

    public RegisterRequest {
        if (email != null) {
            email = email.trim();
        }
    }
}
