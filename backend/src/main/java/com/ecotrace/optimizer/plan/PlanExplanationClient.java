package com.ecotrace.optimizer.plan;

import com.ecotrace.config.AiServiceConfig.AiServiceProperties;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceRequest;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Focus;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Layout;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Source;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;

@Component
class PlanExplanationClient {
    private static final Logger LOG = LoggerFactory.getLogger(PlanExplanationClient.class);
    private static final int MAX_BODY_BYTES = 4096;
    private static final ObjectReader CHOICE_READER = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build().readerFor(JsonNode.class);

    private final boolean enabled;
    private final RestClient client;

    PlanExplanationClient(AiServiceProperties properties) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(Duration.ofSeconds(6));
        this.enabled = properties.enabled();
        this.client = RestClient.builder().baseUrl(properties.url()).requestFactory(factory).build();
    }

    Optional<ChoiceResponse> choose(ChoiceRequest request) {
        if (!enabled) return Optional.empty();
        try {
            return client.post().uri("/ai/explain-plan")
                    .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .exchange((ignored, response) -> {
                        if (response.getStatusCode().value() != HttpStatus.OK.value()) {
                            return rejected("HTTP_STATUS");
                        }
                        var contentType = response.getHeaders().getContentType();
                        if (contentType == null || !MediaType.APPLICATION_JSON.isCompatibleWith(contentType)) {
                            return rejected("CONTENT_TYPE");
                        }
                        return decode(response.getBody().readNBytes(MAX_BODY_BYTES + 1));
                    });
        } catch (RestClientException | InvalidMediaTypeException error) {
            return rejected("UPSTREAM_ERROR");
        }
    }

    private static Optional<ChoiceResponse> decode(byte[] body) {
        if (body.length == 0 || body.length > MAX_BODY_BYTES) return rejected("BODY_SIZE");
        try {
            JsonNode node = CHOICE_READER.readTree(body);
            if (node == null || !node.isObject() || node.size() != 3) return rejected("INVALID_JSON");
            String source = node.path("source").textValue();
            String layout = node.path("layout").textValue();
            String focus = node.path("focus").textValue();
            if (source == null || layout == null || focus == null) return rejected("INVALID_JSON");
            Layout parsedLayout = Layout.valueOf(layout);
            if (parsedLayout == Layout.NOTICE) return rejected("INVALID_CHOICE");
            return Optional.of(new ChoiceResponse(Source.valueOf(source), parsedLayout, Focus.valueOf(focus)));
        } catch (IOException | IllegalArgumentException error) {
            return rejected("INVALID_JSON");
        }
    }

    private static Optional<ChoiceResponse> rejected(String code) {
        LOG.warn("D6_PLAN_EXPLANATION {}", code);
        return Optional.empty();
    }
}
