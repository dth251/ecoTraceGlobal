package com.ecotrace.optimizer.plan;

import com.ecotrace.config.AiServiceConfig.AiServiceProperties;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceRequest;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.ecotrace.optimizer.plan.PlanExplanationFixture.JSON;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.read;
import static org.assertj.core.api.Assertions.assertThat;

class PlanExplanationClientTest {
    private final AtomicInteger count = new AtomicInteger();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private HttpServer server;
    private PlanExplanationClient client;
    private ChoiceRequest request;
    private volatile int status = 200;
    private volatile String response;
    private volatile String contentType = "application/json; charset=utf-8";
    private volatile long delayMillis;

    @BeforeEach
    void start() throws IOException {
        response = read("choice-gemini-stub.json");
        request = JSON.readValue(read("choice-request.json"), ChoiceRequest.class);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ai/explain-plan", exchange -> {
            try (exchange) {
                if (!"/ai/explain-plan".equals(exchange.getRequestURI().toString())
                        || !"POST".equals(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }
                count.incrementAndGet();
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (delayMillis > 0) Thread.sleep(delayMillis);
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                if (contentType != null) exchange.getResponseHeaders().add("Content-Type", contentType);
                exchange.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
                if (status != 204) exchange.getResponseBody().write(bytes);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        client = new PlanExplanationClient(new AiServiceProperties(url(), null, true));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsOnlyTheSixSignalsAndReadsTheThreeChoiceCodes() throws Exception {
        ChoiceResponse actual = client.choose(request).orElseThrow();
        assertThat(JSON.<JsonNode>valueToTree(actual)).isEqualTo(JSON.readTree(response));
        assertThat(JSON.readTree(body.get())).isEqualTo(JSON.readTree(read("choice-request.json")));
        assertThat(authorization.get()).isNull();
        assertThat(count).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 422, 500})
    void rejectsOtherStatusesWithoutRetry(int status) {
        this.status = status;
        assertThat(client.choose(request)).isEmpty();
        assertThat(count).hasValue(1);
    }

    @Test
    void missingOrWrongContentTypeAndOversizeResponseAreRejected() {
        contentType = null;
        assertThat(client.choose(request)).isEmpty();
        contentType = "text/plain";
        assertThat(client.choose(request)).isEmpty();
        contentType = "application/json";
        response += " ".repeat(4096);
        assertThat(client.choose(request)).isEmpty();
        assertThat(count).hasValue(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "chosen result", "[]", "null",
            "{\"source\":\"GEMINI\",\"layout\":\"ACTIONS_FIRST\"}",
            "{\"source\":\"GEMINI\",\"layout\":\"NOTICE\",\"focus\":\"NONE\"}",
            "{\"source\":\"GEMINI\",\"layout\":\"ACTIONS_FIRST\",\"focus\":null}",
            "{\"source\":\"GEMINI\",\"layout\":\"ACTIONS_FIRST\",\"focus\":0}",
            "{\"source\":\"GEMINI\",\"layout\":\"ACTIONS_FIRST\",\"focus\":\" PAYBACK\"}",
            "{\"source\":\"GEMINI\",\"layout\":\"ACTIONS_FIRST\",\"focus\":\"PAYBACK\",\"text\":\"wrong 22\"}",
            "{\"source\":\"GEMINI\",\"layout\":\"ACTIONS_FIRST\",\"focus\":\"PAYBACK\",\"focus\":\"ROOF_USE\"}",
            "{\"source\":\"GEMINI\",\"layout\":\"ACTIONS_FIRST\",\"focus\":\"PAYBACK\"}{}"})
    void rejectsInvalidChoices(String response) {
        this.response = response;
        assertThat(client.choose(request)).isEmpty();
        assertThat(count).hasValue(1);
    }

    @Test
    void readTimeoutDoesNotRetry() {
        delayMillis = 7_000;
        assertThat(client.choose(request)).isEmpty();
        assertThat(count).hasValue(1);
    }

    @Test
    void disabledAndConnectionRefusedReturnNoChoice() {
        String url = url();
        var disabled = new PlanExplanationClient(new AiServiceProperties(url, null, false));
        assertThat(disabled.choose(request)).isEmpty();
        server.stop(0);
        assertThat(client.choose(request)).isEmpty();
        assertThat(count).hasValue(0);
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
