package com.winwin.auth.process;

import com.winwin.auth.error.ApiException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class DataApiClient {

    static final String FAILURE = "transform failed";

    private static final Logger log = LoggerFactory.getLogger(DataApiClient.class);

    private final RestClient restClient;
    private final String internalToken;

    public DataApiClient(RestClient dataApiRestClient, @Value("${internal.token}") String internalToken) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new IllegalStateException("INTERNAL_TOKEN must not be blank");
        }
        this.restClient = dataApiRestClient;
        this.internalToken = internalToken;
    }

    public String transform(String text) {
        try {
            ResponseBody response = restClient.post()
                    .uri("/api/transform")
                    .header("X-Internal-Token", internalToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new RequestBody(text))
                    .retrieve()
                    .onStatus(status -> status.isError(), (request, responseSpec) -> {
                        throw new ApiException(HttpStatus.BAD_GATEWAY, FAILURE);
                    })
                    .body(ResponseBody.class);
            if (response == null || response.result() == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, FAILURE);
            }
            return response.result();
        } catch (ApiException exception) {
            throw exception;
        } catch (RestClientException exception) {
            log.warn("data-api transform failed: {}", exception.getClass().getSimpleName());
            throw new ApiException(HttpStatus.BAD_GATEWAY, FAILURE);
        }
    }

    private record RequestBody(String text) {
    }

    private record ResponseBody(String result) {
    }
}
