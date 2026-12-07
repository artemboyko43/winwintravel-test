package com.winwin.data.transform;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "INTERNAL_TOKEN=test-internal-token")
class TransformControllerTest {

    private static final String TOKEN = "test-internal-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthDoesNotNeedTheInternalToken() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("up"));
    }

    @Test
    void helloBecomesOlleh() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/transform")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello"}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        Map<String, Object> body = objectMapper.readValue(
                result.getResponse().getContentAsString(), new TypeReference<>() {});
        assertThat(body).containsOnlyKeys("result");
        assertThat(body.get("result")).isEqualTo("OLLEH");
    }

    @Test
    void reversesASurrogatePairThroughTheApi() throws Exception {
        mockMvc.perform(post("/api/transform")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"a😀"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("😀A"));
    }

    @Test
    void missingAndWrongTokensShareOneForbiddenResponse() throws Exception {
        String missing = forbidden(null);
        String wrong = forbidden("not-the-token");

        assertThat(missing).isEqualTo(wrong);
        assertThat(objectMapper.readTree(missing).get("error").asText()).isEqualTo("forbidden");
        assertThat(objectMapper.readTree(missing).get("status").asInt()).isEqualTo(403);
        assertThat(missing).doesNotContain(TOKEN);
    }

    @Test
    void prefixOfTheTokenIsRejected() throws Exception {
        mockMvc.perform(post("/api/transform")
                        .header("X-Internal-Token", "test-internal")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"hello"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("forbidden"));
    }

    @Test
    void blankTextIsRejected() throws Exception {
        mockMvc.perform(post("/api/transform")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("text is required"))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void malformedBodyIsRejected() throws Exception {
        mockMvc.perform(post("/api/transform")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("request body is invalid"));
    }

    private String forbidden(String token) throws Exception {
        var request = post("/api/transform")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"text":"hello"}
                        """);
        if (token != null) {
            request.header("X-Internal-Token", token);
        }
        return mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }
}
