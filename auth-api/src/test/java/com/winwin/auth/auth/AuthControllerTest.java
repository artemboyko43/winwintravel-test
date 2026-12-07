package com.winwin.auth.auth;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import javax.crypto.SecretKey;

import com.winwin.auth.persistence.PostgresContainer;
import com.winwin.auth.user.User;
import com.winwin.auth.user.UserRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository users;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        PostgresContainer.register(registry);
    }

    @Test
    void registerStoresABcryptHashAndReturnsTheAccount() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"  A@A.com  ","password":"pass"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        Map<String, Object> body = json(result);
        assertThat(body).containsOnlyKeys("id", "email");
        assertThat(body.get("email")).isEqualTo("a@a.com");

        User stored = users.findByEmail("a@a.com").orElseThrow();
        assertThat(stored.getId()).isEqualTo(UUID.fromString(body.get("id").toString()));
        assertThat(stored.getPasswordHash()).isNotEqualTo("pass");
        assertThat(stored.getPasswordHash()).startsWith("$2");
        assertThat(new BCryptPasswordEncoder().matches("pass", stored.getPasswordHash())).isTrue();
    }

    @Test
    void duplicateEmailIsRejectedIgnoringCase() throws Exception {
        register("a@a.com", "pass");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"A@A.com","password":"other"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("email already registered"))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void loginReturnsOnlyATokenForTheSamplePassword() throws Exception {
        register("a@a.com", "pass");

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"a@a.com","password":"pass"}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        Map<String, Object> body = json(result);
        assertThat(body).containsOnlyKeys("token");
        String token = body.get("token").toString();
        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        assertThat(payload).contains(users.findByEmail("a@a.com").orElseThrow().getId().toString());
        assertThat(payload).doesNotContain("pass");
        assertThat(payload).doesNotContain("a@a.com");
    }

    @Test
    void unknownEmailAndWrongPasswordShareOneResponse() throws Exception {
        register("a@a.com", "pass");

        String unknown = errorBody("""
                {"email":"missing@a.com","password":"pass"}
                """);
        String wrongPassword = errorBody("""
                {"email":"a@a.com","password":"nope"}
                """);

        assertThat(unknown).isEqualTo(wrongPassword);
        assertThat(objectMapper.readTree(unknown).get("error").asText()).isEqualTo("invalid credentials");
        assertThat(objectMapper.readTree(unknown).get("status").asInt()).isEqualTo(401);
    }

    @Test
    void blankPasswordAndInvalidEmailAreRejected() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"a@a.com","password":"  "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("password is required"))
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","password":"pass"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("email must be a valid address"));
    }

    @Test
    void malformedBodyIsRejected() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("request body is invalid"));
    }

    @Test
    void healthStaysPublicAndProcessRequiresABearerToken() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("up"));

        mockMvc.perform(post("/api/process")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("authentication required"))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void validTokenPassesSecurity() throws Exception {
        register("a@a.com", "pass");
        String token = login("a@a.com", "pass");

        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello"}
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("transform failed"))
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    void garbageTokenIsRejected() throws Exception {
        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid or expired token"));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() throws Exception {
        register("a@a.com", "pass");
        UUID userId = users.findByEmail("a@a.com").orElseThrow().getId();
        SecretKey otherKey = Keys.hmacShaKeyFor("abcdef0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject(userId.toString())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(otherKey)
                .compact();

        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid or expired token"));
    }

    @Test
    void tokenForADeletedUserIsRejected() throws Exception {
        register("a@a.com", "pass");
        String token = login("a@a.com", "pass");
        users.deleteById(users.findByEmail("a@a.com").orElseThrow().getId());

        mockMvc.perform(post("/api/process")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid or expired token"));
    }

    private void register(String email, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated());
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).get("token").toString();
    }

    private String errorBody(String json) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private Map<String, Object> json(MvcResult result) throws Exception {
        return objectMapper.readValue(result.getResponse().getContentAsString(), new TypeReference<>() {
        });
    }
}
