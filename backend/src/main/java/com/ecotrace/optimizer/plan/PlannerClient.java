package com.ecotrace.optimizer.plan;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.config.AiServiceConfig.AiServiceProperties;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverResponse;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

@Component
public class PlannerClient {
    private static final ObjectReader RESPONSE_READER = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build().readerFor(SolverResponse.class);

    private final boolean enabled;
    private final RestClient client;

    public PlannerClient(AiServiceProperties properties) {
        enabled = properties.enabled();
        var transport = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(1)).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofSeconds(3));
        client = RestClient.builder().baseUrl(properties.url()).requestFactory(factory).build();
    }

    public SolverResponse solve(SolverRequest request) {
        if (!enabled) throw unavailable();
        byte[] body;
        try {
            body = client.post().uri("/ai/plan").contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON).body(request).retrieve().body(byte[].class);
        } catch (RestClientResponseException error) {
            if (error.getStatusCode().value() == 504) throw timeout();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "PLANNER_UPSTREAM_ERROR", "Solver request failed");
        } catch (ResourceAccessException error) {
            if (isTimeout(error)) throw timeout();
            throw unavailable();
        } catch (RestClientException error) {
            if (isTimeout(error)) throw timeout();
            throw invalidResponse();
        }
        if (body == null || body.length == 0) throw invalidResponse();
        try {
            SolverResponse response = RESPONSE_READER.readValue(body);
            if (response == null) throw invalidResponse();
            return response;
        } catch (IOException error) {
            throw invalidResponse();
        }
    }

    private static boolean isTimeout(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException
                    || cause instanceof TimeoutException) return true;
        }
        return false;
    }

    static ApiException invalidResponse() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "INVALID_PLANNER_RESPONSE", "Invalid solver response");
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PLANNER_UNAVAILABLE", "Solver is unavailable");
    }

    private static ApiException timeout() {
        return new ApiException(HttpStatus.GATEWAY_TIMEOUT, "PLANNER_TIMEOUT", "Solver timed out");
    }
}
