package com.winwin.auth.persistence;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

public final class PostgresContainer {

    public static final String JWT_SECRET = "0123456789abcdef0123456789abcdef";

    public static final String INTERNAL_TOKEN = "test-internal-token";

    public static final PostgreSQLContainer<?> INSTANCE = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        INSTANCE.start();
    }

    private PostgresContainer() {
    }

    public static void register(DynamicPropertyRegistry registry) {
        registry.add("POSTGRES_URL", INSTANCE::getJdbcUrl);
        registry.add("POSTGRES_USER", INSTANCE::getUsername);
        registry.add("POSTGRES_PASSWORD", INSTANCE::getPassword);
        registry.add("JWT_SECRET", () -> JWT_SECRET);
        registry.add("INTERNAL_TOKEN", () -> INTERNAL_TOKEN);
        registry.add("DATA_API_URL", () -> "http://127.0.0.1:1");
    }
}
