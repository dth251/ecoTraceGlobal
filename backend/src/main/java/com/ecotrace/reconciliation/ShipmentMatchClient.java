package com.ecotrace.reconciliation;

import com.ecotrace.ai.dto.AiDtos.ShipmentMatchRequest;
import com.ecotrace.ai.dto.AiDtos.ShipmentMatchResponse;
import com.ecotrace.config.AiServiceConfig.AiServiceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Optional;

@Component
public class ShipmentMatchClient {
    private static final Logger log = LoggerFactory.getLogger(ShipmentMatchClient.class);
    private final boolean enabled;
    private final RestClient client;

    public ShipmentMatchClient(AiServiceProperties properties) {
        enabled = properties.enabled();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(Duration.ofSeconds(2));
        client = RestClient.builder().baseUrl(properties.url()).requestFactory(factory).build();
    }

    public Optional<ShipmentMatchResponse> compare(ShipmentMatchRequest request) {
        if (!enabled) return Optional.empty();
        try {
            return Optional.ofNullable(client.post().uri("/ai/match-shipments")
                    .contentType(MediaType.APPLICATION_JSON).body(request).retrieve()
                    .body(ShipmentMatchResponse.class));
        } catch (RestClientException e) {
            log.warn("Shipment matching service unavailable ({})", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
