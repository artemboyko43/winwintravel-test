package com.winwin.auth.process;

import jakarta.validation.constraints.NotBlank;

public record ProcessRequest(
        @NotBlank(message = "text is required")
        String text) {
}
