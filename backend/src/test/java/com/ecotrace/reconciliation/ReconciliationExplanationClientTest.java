package com.ecotrace.reconciliation;

import com.ecotrace.ai.dto.AiDtos.ExplainReconciliationRequest;
import com.ecotrace.config.AiServiceConfig.AiServiceProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ReconciliationExplanationClientTest {
    private static final Path FIXTURES = Path.of("..", "ai-service", "tests", "fixtures", "b7");
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer server;
    private int status = 200;
    private String response;
    private Duration latency = Duration.ZERO;

    @BeforeEach
    void start() throws Exception {
        response = Files.readString(FIXTURES.resolve("ambiguous.response.json"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ai/explain-reconciliation", exchange -> {
            calls.incrementAndGet();
            try (exchange) {
                method.set(exchange.getRequestMethod());
                contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (!latency.isZero()) Thread.sleep(latency);
                if (status == 204) {
                    exchange.sendResponseHeaders(status, -1);
                    return;
                }
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void roundTripsThePythonFixture() throws Exception {
        var answer = client(true).explain(request()).orElseThrow();
        assertThat(answer.items()).singleElement().satisfies(item -> {
            assertThat(item.textVi()).startsWith("Có nhiều hóa đơn");
            assertThat(item.documentIds()).isEqualTo(request().items().getFirst().documentIds());
        });
        assertThat(method.get()).isEqualTo("POST");
        assertThat(contentType.get()).startsWith("application/json");
        assertThat(mapper.readTree(body.get())).isEqualTo(mapper.readTree(Files.readString(FIXTURES.resolve("ambiguous.request.json"))));
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 422, 500})
    void unavailableOnHttpFailure(int status) throws Exception {
        this.status = status;
        assertThat(client(true).explain(request())).isEmpty();
        assertThat(calls).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{bad json", "{\"items\":[],\"extra\":1}", "{\"items\":[],\"items\":[]}"})
    void unavailableWhenEnvelopeIsInvalid(String json) throws Exception {
        response = json;
        assertThat(client(true).explain(request())).isEmpty();
    }

    @Test
    void rejectsInvalidItemWithoutLosingItsKey() throws Exception {
        response = response.replace("\"action\": \"COMPARE_PARTIES\"", "\"action\": 2");
        assertThat(client(true).explain(request()).orElseThrow().items()).singleElement().satisfies(item -> {
            assertThat(item.key()).isEqualTo("SHIPMENT_MATCH:0");
            assertThat(item.action()).isNull();
        });
    }

    @Test
    void disabledSkipsHttp() throws Exception {
        assertThat(client(false).explain(request())).isEmpty();
        assertThat(calls).hasValue(0);
    }

    @Test
    void timesOutWithoutRetry() throws Exception {
        latency = Duration.ofSeconds(8);
        long start = System.nanoTime();
        assertThat(client(true).explain(request())).isEmpty();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(8));
        assertThat(calls).hasValue(1);
    }

    private ReconciliationExplanationClient client(boolean enabled) {
        var properties = new AiServiceProperties("http://127.0.0.1:" + server.getAddress().getPort(), null, enabled);
        return new ReconciliationExplanationClient(properties, mapper);
    }

    private ExplainReconciliationRequest request() throws java.io.IOException {
        return mapper.readValue(Files.readString(FIXTURES.resolve("ambiguous.request.json")), ExplainReconciliationRequest.class);
    }
}
