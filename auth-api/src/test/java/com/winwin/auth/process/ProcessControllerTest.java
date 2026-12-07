package com.winwin.auth.process;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.winwin.auth.persistence.PostgresContainer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProcessControllerTest {

    private static final HttpServer DATA_API = startDataApi();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProcessingLogRepository logs;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        PostgresContainer.register(registry);
        registry.add("DATA_API_URL", () -> "http://127.0.0.1:" + DATA_API.getAddress().getPort());
        registry.add("DATA_API_CONNECT_TIMEOUT", () -> "500ms");
        registry.add("DATA_API_READ_TIMEOUT", () -> "500ms");
    }

    @AfterAll
    static void stopDataApi() {
        DATA_API.stop(0);
    }

    @BeforeEach
    void resetStub() {
        Stub.calls.set(0);
        Stub.lastToken = null;
        Stub.lastBody = null;
        Stub.behavior = Behavior.OK;
    }

    @Test
    void returnsTheDownstreamResultAndStoresOneLogRow() throws Exception {
        String token = registerAndLogin("a@a.com");
        UUID userId = userIdOf("a@a.com");

        MvcResult result = mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello","userId":"00000000-0000-0000-0000-000000000000"}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        Map<String, Object> body = json(result);
        assertThat(body).containsOnlyKeys("result");
        assertThat(body.get("result")).isEqualTo("from-data-api");
        assertThat(Stub.calls).hasValue(1);
        assertThat(Stub.lastToken).isEqualTo(PostgresContainer.INTERNAL_TOKEN);
        assertThat(objectMapper.readTree(Stub.lastBody).get("text").asText()).isEqualTo("hello");

        assertThat(logs.findAll()).singleElement().satisfies(entry -> {
            assertThat(entry.getUserId()).isEqualTo(userId);
            assertThat(entry.getInputText()).isEqualTo("hello");
            assertThat(entry.getOutputText()).isEqualTo("from-data-api");
            assertThat(entry.getCreatedAt()).isCloseTo(Instant.now(), within(5, ChronoUnit.SECONDS));
        });
    }

    @Test
    void storesTheTextExactlyAsTheClientSentIt() throws Exception {
        String token = registerAndLogin("a@a.com");

        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":" Hello "}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("from-data-api"));

        assertThat(logs.findAll()).singleElement()
                .extracting(ProcessingLog::getInputText)
                .isEqualTo(" Hello ");
        assertThat(objectMapper.readTree(Stub.lastBody).get("text").asText()).isEqualTo(" Hello ");
    }

    @Test
    void downstreamErrorWritesNoRowAndHidesTheUpstreamBody() throws Exception {
        Stub.behavior = Behavior.STATUS_500;
        String token = registerAndLogin("a@a.com");

        String response = errorResponse(token, "{\"text\":\"hello\"}");

        assertThat(response).doesNotContain("secret-upstream");
        assertThat(objectMapper.readTree(response).get("error").asText()).isEqualTo("transform failed");
        assertThat(objectMapper.readTree(response).get("status").asInt()).isEqualTo(502);
        assertThat(logs.count()).isZero();
    }

    @Test
    void missingResultWritesNoRow() throws Exception {
        Stub.behavior = Behavior.NO_RESULT;
        String token = registerAndLogin("a@a.com");

        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello"}
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("transform failed"));

        assertThat(logs.count()).isZero();
    }

    @Test
    void readTimeoutWritesNoRow() throws Exception {
        Stub.behavior = Behavior.SLEEP;
        String token = registerAndLogin("a@a.com");

        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello"}
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("transform failed"));

        assertThat(logs.count()).isZero();
    }

    @Test
    void missingTokenDoesNotCallDataApi() throws Exception {
        mockMvc.perform(post("/api/process")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("authentication required"));

        assertThat(Stub.calls).hasValue(0);
        assertThat(logs.count()).isZero();
    }

    @Test
    void blankTextDoesNotCallDataApi() throws Exception {
        String token = registerAndLogin("a@a.com");

        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"  "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("text is required"));

        assertThat(Stub.calls).hasValue(0);
        assertThat(logs.count()).isZero();
    }

    private String registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"pass\"}"))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"pass\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return json(login).get("token").toString();
    }

    private UUID userIdOf(String email) throws Exception {
        MvcResult registered = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"pass\"}"))
                .andReturn();
        String token = json(registered).get("token").toString();
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        return UUID.fromString(objectMapper.readTree(payload).get("sub").asText());
    }

    private String errorResponse(String token, String body) throws Exception {
        return mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadGateway())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private Map<String, Object> json(MvcResult result) throws Exception {
        return objectMapper.readValue(result.getResponse().getContentAsString(), new TypeReference<>() {
        });
    }

    private static HttpServer startDataApi() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/transform", Stub::handle);
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private enum Behavior {
        OK, STATUS_500, NO_RESULT, SLEEP
    }

    private static final class Stub {

        private static final AtomicInteger calls = new AtomicInteger();
        private static volatile String lastToken;
        private static volatile String lastBody;
        private static volatile Behavior behavior = Behavior.OK;

        private static void handle(HttpExchange exchange) throws IOException {
            calls.incrementAndGet();
            lastToken = exchange.getRequestHeaders().getFirst("X-Internal-Token");
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (behavior == Behavior.SLEEP) {
                try {
                    Thread.sleep(1_500);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] payload = switch (behavior) {
                case STATUS_500 -> "{\"result\":\"secret-upstream\"}".getBytes(StandardCharsets.UTF_8);
                case NO_RESULT -> "{}".getBytes(StandardCharsets.UTF_8);
                default -> "{\"result\":\"from-data-api\"}".getBytes(StandardCharsets.UTF_8);
            };
            int status = behavior == Behavior.STATUS_500 ? 500 : 200;
            try {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, payload.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(payload);
                }
            } catch (IOException ignored) {
                // The client gave up on a read timeout.
            } finally {
                exchange.close();
            }
        }
    }
}
