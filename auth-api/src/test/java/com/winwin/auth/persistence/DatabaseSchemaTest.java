package com.winwin.auth.persistence;

import java.time.Instant;
import java.util.UUID;

import com.winwin.auth.process.ProcessingLog;
import com.winwin.auth.process.ProcessingLogRepository;
import com.winwin.auth.user.User;
import com.winwin.auth.user.UserRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers
@Transactional
class DatabaseSchemaTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("POSTGRES_URL", POSTGRES::getJdbcUrl);
        registry.add("POSTGRES_USER", POSTGRES::getUsername);
        registry.add("POSTGRES_PASSWORD", POSTGRES::getPassword);
    }

    @Autowired
    private UserRepository users;

    @Autowired
    private ProcessingLogRepository logs;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Test
    void flywayAppliesTheInitialSchema() {
        Integer version = jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '1' and success = true",
                Integer.class);
        assertThat(version).isEqualTo(1);

        assertThat(columnType("users", "id")).isEqualTo("uuid");
        assertThat(columnType("users", "email")).isEqualTo("character varying");
        assertThat(columnLength("users", "email")).isEqualTo(255);
        assertThat(columnType("users", "password_hash")).isEqualTo("character varying");
        assertThat(columnLength("users", "password_hash")).isEqualTo(255);
        assertThat(isNullable("users", "email")).isFalse();
        assertThat(isNullable("users", "password_hash")).isFalse();

        assertThat(columnType("processing_log", "user_id")).isEqualTo("uuid");
        assertThat(columnType("processing_log", "input_text")).isEqualTo("text");
        assertThat(columnType("processing_log", "output_text")).isEqualTo("text");
        assertThat(columnType("processing_log", "created_at")).isEqualTo("timestamp with time zone");
        assertThat(isNullable("processing_log", "input_text")).isFalse();
        assertThat(isNullable("processing_log", "output_text")).isFalse();
        assertThat(isNullable("processing_log", "created_at")).isFalse();

        Integer uniqueEmail = jdbc.queryForObject("""
                select count(*)
                from information_schema.table_constraints
                where table_name = 'users'
                  and constraint_type = 'UNIQUE'
                  and constraint_name = 'users_email_key'
                """, Integer.class);
        assertThat(uniqueEmail).isEqualTo(1);

        String referencedTable = jdbc.queryForObject("""
                select ccu.table_name
                from information_schema.table_constraints tc
                join information_schema.constraint_column_usage ccu
                  on ccu.constraint_name = tc.constraint_name
                 and ccu.table_schema = tc.table_schema
                join information_schema.key_column_usage kcu
                  on kcu.constraint_name = tc.constraint_name
                 and kcu.table_schema = tc.table_schema
                where tc.table_name = 'processing_log'
                  and tc.constraint_type = 'FOREIGN KEY'
                  and kcu.column_name = 'user_id'
                """, String.class);
        assertThat(referencedTable).isEqualTo("users");

        Integer userIndex = jdbc.queryForObject("""
                select count(*)
                from pg_indexes
                where tablename = 'processing_log'
                  and indexname = 'idx_processing_log_user_id'
                """, Integer.class);
        assertThat(userIndex).isEqualTo(1);
    }

    @Test
    void storesAUserAndTheProcessingLog() {
        UUID userId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-12-07T16:30:00Z");

        users.saveAndFlush(new User(userId, "a@a.com", "hash"));
        logs.saveAndFlush(new ProcessingLog(logId, userId, "hello", "OLLEH", createdAt));
        entityManager.clear();

        User storedUser = users.findByEmail("a@a.com").orElseThrow();
        ProcessingLog storedLog = logs.findById(logId).orElseThrow();

        assertThat(storedUser.getId()).isEqualTo(userId);
        assertThat(storedUser.getEmail()).isEqualTo("a@a.com");
        assertThat(storedUser.getPasswordHash()).isEqualTo("hash");
        assertThat(storedLog.getUserId()).isEqualTo(userId);
        assertThat(storedLog.getInputText()).isEqualTo("hello");
        assertThat(storedLog.getOutputText()).isEqualTo("OLLEH");
        assertThat(storedLog.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    void rejectsADuplicateEmail() {
        users.saveAndFlush(new User(UUID.randomUUID(), "a@a.com", "hash"));

        assertThatThrownBy(() -> users.saveAndFlush(new User(UUID.randomUUID(), "a@a.com", "other")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsALogForAnUnknownUser() {
        assertThatThrownBy(() -> logs.saveAndFlush(new ProcessingLog(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "hello",
                "OLLEH",
                Instant.parse("2026-12-07T16:30:00Z"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private String columnType(String table, String column) {
        return jdbc.queryForObject("""
                select data_type
                from information_schema.columns
                where table_name = ? and column_name = ?
                """, String.class, table, column);
    }

    private Integer columnLength(String table, String column) {
        return jdbc.queryForObject("""
                select character_maximum_length
                from information_schema.columns
                where table_name = ? and column_name = ?
                """, Integer.class, table, column);
    }

    private boolean isNullable(String table, String column) {
        String nullable = jdbc.queryForObject("""
                select is_nullable
                from information_schema.columns
                where table_name = ? and column_name = ?
                """, String.class, table, column);
        return "YES".equals(nullable);
    }
}
