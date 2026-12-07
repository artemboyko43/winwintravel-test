package com.winwin.auth.process;

import java.time.Duration;

import com.winwin.auth.error.ApiException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataApiClientTest {

    @Test
    void blankTokenPreventsStartup() {
        assertThatThrownBy(() -> new DataApiClient(restClient("http://127.0.0.1:1"), "  "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("INTERNAL_TOKEN must not be blank");
    }

    @Test
    void unreachableServiceIsABadGatewayAndDoesNotLeakTheToken() {
        DataApiClient client = new DataApiClient(restClient("http://127.0.0.1:1"), "test-internal-token");

        assertThatThrownBy(() -> client.transform("hello"))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException apiException = (ApiException) error;
                    assertThat(apiException.status()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(apiException.getMessage()).isEqualTo("transform failed");
                    assertThat(apiException.getMessage()).doesNotContain("test-internal-token");
                });
    }

    private static RestClient restClient(String baseUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(200));
        requestFactory.setReadTimeout(Duration.ofMillis(200));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }
}
