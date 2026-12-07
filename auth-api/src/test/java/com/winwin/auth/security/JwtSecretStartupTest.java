package com.winwin.auth.security;

import com.winwin.auth.AuthApiApplication;
import com.winwin.auth.persistence.PostgresContainer;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtSecretStartupTest {

    @Test
    void shortSecretPreventsStartup() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(AuthApiApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "POSTGRES_URL=" + PostgresContainer.INSTANCE.getJdbcUrl(),
                        "POSTGRES_USER=" + PostgresContainer.INSTANCE.getUsername(),
                        "POSTGRES_PASSWORD=" + PostgresContainer.INSTANCE.getPassword(),
                        "JWT_SECRET=short",
                        "INTERNAL_TOKEN=" + PostgresContainer.INTERNAL_TOKEN,
                        "spring.main.banner-mode=off")
                .run())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("JWT_SECRET must be at least 32 bytes");
    }
}
