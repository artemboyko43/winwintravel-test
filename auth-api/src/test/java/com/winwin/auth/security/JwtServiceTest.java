package com.winwin.auth.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.jsonwebtoken.JwtException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final Instant ISSUED_AT = Instant.parse("2026-12-07T12:00:00Z");

    @Test
    void tokenSubjectIsTheUserId() {
        UUID userId = UUID.randomUUID();
        JwtService jwtService = jwtService(Clock.fixed(ISSUED_AT, ZoneOffset.UTC), SECRET);

        String token = jwtService.issue(userId);

        assertThat(jwtService.parseUserId(token)).isEqualTo(userId);
    }

    @Test
    void expiredTokenIsRejected() {
        UUID userId = UUID.randomUUID();
        JwtService issuer = jwtService(Clock.fixed(ISSUED_AT, ZoneOffset.UTC), SECRET);
        String token = issuer.issue(userId);
        JwtService later = jwtService(Clock.fixed(ISSUED_AT.plus(Duration.ofMinutes(6)), ZoneOffset.UTC), SECRET);

        assertThatThrownBy(() -> later.parseUserId(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void secretShorterThan32BytesIsRejected() {
        assertThatThrownBy(() -> jwtService(Clock.systemUTC(), "0123456789abcdef0123456789abcde"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("JWT_SECRET must be at least 32 bytes");
    }

    @Test
    void secretOf32BytesIsAccepted() {
        UUID userId = UUID.randomUUID();
        JwtService jwtService = jwtService(Clock.fixed(ISSUED_AT, ZoneOffset.UTC), SECRET);

        assertThat(jwtService.parseUserId(jwtService.issue(userId))).isEqualTo(userId);
    }

    private static JwtService jwtService(Clock clock, String secret) {
        return new JwtService(secret, Duration.ofMinutes(5), clock);
    }
}
