package com.ecotrace.optimizer.plan;

import com.ecotrace.config.AiServiceConfig.AiServiceProperties;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.ecotrace.optimizer.plan.PlannerInputsTest.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

class PlannerClientTest {
    private static final Path FIXTURES = Path.of("..", "ai-service", "tests", "fixtures", "d3");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> received = new AtomicReference<>();
    private final AtomicReference<String> protocol = new AtomicReference<>();
    private final AtomicReference<String> upgrade = new AtomicReference<>();
    private HttpServer stub;
    private PlannerClient client;
    private SolverRequest request;
    private volatile int status;
    private volatile String response;
    private volatile long delay;

    @BeforeEach
    void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/ai/plan", exchange -> {
            try (exchange) {
                if (!"/ai/plan".equals(exchange.getRequestURI().getPath())
                        || !"POST".equals(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }
                requests.incrementAndGet();
                protocol.set(exchange.getProtocol());
                upgrade.set(exchange.getRequestHeaders().getFirst("Upgrade"));
                received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (delay > 0) Thread.sleep(delay);
                byte[] payload = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, payload.length);
                exchange.getResponseBody().write(payload);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        stub.start();
        client = new PlannerClient(new AiServiceProperties(url(), null, true));
        request = JSON.readValue(FIXTURES.resolve("solve-request.json").toFile(), SolverRequest.class);
        status = 200;
        response = Files.readString(FIXTURES.resolve("solve-response.json"));
    }

    @AfterEach
    void stopStub() {
        stub.stop(0);
    }

    @Test
    void realHttpMatchesSharedContract() throws IOException {
        var solved = client.solve(request);
        assertThat(JSON.<JsonNode>valueToTree(solved)).isEqualTo(JSON.readTree(response));
        assertThat(JSON.readTree(received.get())).isEqualTo(JSON.readTree(FIXTURES.resolve("solve-request.json").toFile()));
        assertThat(protocol).hasValue("HTTP/1.1");
        assertThat(upgrade.get()).isNull();
        assertThat(requests).hasValue(1);
    }

    @Test
    void rejectsExtraOrCoercedFieldsAndBadJson() {
        for (String malformed : new String[]{
                "invalid",
                "{\"status\":\"OPTIMAL\",\"selection\":[],\"total\":0}",
                "{\"status\":\"OPTIMAL\",\"selection\":[{\"code\":\"LED_LIGHTING\",\"lots\":1.0}]}",
                "{\"status\":\"OPTIMAL\",\"selection\":[{\"code\":\"LED_LIGHTING\",\"lots\":\"1\"}]}"}) {
            response = malformed;
            assertCode(() -> client.solve(request), "INVALID_PLANNER_RESPONSE");
        }
        assertThat(requests).hasValue(4);
    }

    @Test
    void mapsUpstreamErrorsWithoutRetry() {
        status = 422;
        assertCode(() -> client.solve(request), "PLANNER_UPSTREAM_ERROR");
        status = 504;
        assertCode(() -> client.solve(request), "PLANNER_TIMEOUT");
        assertThat(requests).hasValue(2);
    }

    @Test
    void mapsReadTimeout() {
        delay = 4_000L;
        assertCode(() -> client.solve(request), "PLANNER_TIMEOUT");
        assertThat(requests).hasValue(1);
    }

    @Test
    void disabledClientMakesNoRequest() {
        var disabled = new PlannerClient(new AiServiceProperties(url(), null, false));
        assertCode(() -> disabled.solve(request), "PLANNER_UNAVAILABLE");
        assertThat(requests).hasValue(0);
    }

    private String url() {
        return "http://127.0.0.1:" + stub.getAddress().getPort();
    }
}
