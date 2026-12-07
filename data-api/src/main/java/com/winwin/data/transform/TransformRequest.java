package com.winwin.data.transform;

import jakarta.validation.constraints.NotBlank;

public record TransformRequest(
        @NotBlank(message = "text is required")
        String text) {
}
