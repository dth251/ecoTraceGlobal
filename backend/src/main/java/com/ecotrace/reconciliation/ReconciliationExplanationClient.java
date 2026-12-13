package com.ecotrace.reconciliation;

import com.ecotrace.ai.dto.AiDtos.ExplainReconciliationRequest;
import com.ecotrace.ai.dto.AiDtos.ExplainReconciliationResponse;
import com.ecotrace.ai.dto.AiDtos.ExplanationOutput;
import com.ecotrace.config.AiServiceConfig.AiServiceProperties;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Component
public class ReconciliationExplanationClient {
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final Set<String> BASE_FIELDS = Set.of("key", "code", "status", "reason", "source", "document_ids");
    private static final Set<String> RENDERED_FIELDS = Set.of(
            "key", "code", "status", "reason", "source", "document_ids", "action",
            "text_vi", "text_en", "next_vi", "next_en");

    private final boolean enabled;
    private final RestClient client;
    private final ObjectReader reader;

    public ReconciliationExplanationClient(AiServiceProperties properties, ObjectMapper mapper) {
        enabled = properties.enabled();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(Duration.ofSeconds(6));
        client = RestClient.builder().baseUrl(properties.url()).requestFactory(factory).build();
        reader = mapper.readerFor(JsonNode.class)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public Optional<ExplainReconciliationResponse> explain(ExplainReconciliationRequest request) {
        if (!enabled) return Optional.empty();
        try {
            return client.post().uri("/ai/explain-reconciliation")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .exchange((ignored, response) -> {
                        if (!response.getStatusCode().is2xxSuccessful()) return Optional.empty();
                        byte[] body = response.getBody().readNBytes(MAX_BODY_BYTES + 1);
                        return body.length == 0 || body.length > MAX_BODY_BYTES ? Optional.empty() : decode(body);
                    });
        } catch (RestClientException e) {
            return Optional.empty();
        }
    }

    private Optional<ExplainReconciliationResponse> decode(byte[] body) throws IOException {
        JsonNode root = reader.readTree(body);
        if (root == null || !root.isObject() || root.size() != 1) return Optional.empty();
        JsonNode items = root.path("items");
        if (!items.isArray() || items.isEmpty() || items.size() > 8) return Optional.empty();
        List<ExplanationOutput> decoded = new ArrayList<>(items.size());
        for (JsonNode item : items) {
            String key = text(item, "key");
            if (key == null) return Optional.empty();
            decoded.add(decodeItem(item, key));
        }
        return Optional.of(new ExplainReconciliationResponse(List.copyOf(decoded)));
    }

    private static ExplanationOutput decodeItem(JsonNode node, String key) {
        String source = text(node, "source");
        boolean backend = "BACKEND".equals(source);
        Set<String> expected = backend ? BASE_FIELDS : RENDERED_FIELDS;
        Set<String> fields = new HashSet<>();
        node.fieldNames().forEachRemaining(fields::add);
        List<UUID> documents = documentIds(node.path("document_ids"));
        if (!expected.equals(fields) || documents == null
                || expected.stream().anyMatch(f -> !"document_ids".equals(f) && !node.path(f).isTextual())) {
            // Keep the key so validation can isolate a malformed item from its siblings.
            return new ExplanationOutput(key, null, null, null, null, null, null, null, null, null, null);
        }
        return new ExplanationOutput(key, text(node, "code"), text(node, "status"), text(node, "reason"), source,
                text(node, "action"), text(node, "text_vi"), text(node, "text_en"),
                text(node, "next_vi"), text(node, "next_en"), documents);
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).textValue();
    }

    private static List<UUID> documentIds(JsonNode nodes) {
        if (!nodes.isArray() || nodes.size() > 6) return null;
        List<UUID> ids = new ArrayList<>(nodes.size());
        for (JsonNode node : nodes) {
            UUID id = ExplanationEvidence.uuid(node.textValue());
            if (id == null || ids.contains(id)) return null;
            ids.add(id);
        }
        return List.copyOf(ids);
    }
}
