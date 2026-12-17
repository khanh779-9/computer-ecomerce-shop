package com.techzone.engagement.infrastructure.client;

import com.techzone.engagement.domain.port.CatalogReviewStatsPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/** Propagates aggregated review stats to the Catalog owner through its internal API. */
@Component
public class HttpCatalogReviewStatsClient implements CatalogReviewStatsPort {

    private static final String INTERNAL_HEADER = "X-Internal-Token";

    private final RestClient client;
    private final String internalToken;

    public HttpCatalogReviewStatsClient(
            @Value("${techzone.engagement.catalog-base-url:http://localhost:8081}") String baseUrl,
            @Value("${techzone.engagement.internal-api-key:}") String internalToken
    ) {
        this.client = RestClient.create(baseUrl);
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    @Override
    public void updateReviewStats(Long productId, double rating, int reviewCount) {
        client.post()
                .uri("/api/catalog/v1/internal/products/{id}/review-stats", productId)
                .header(INTERNAL_HEADER, internalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("rating", rating, "reviewCount", reviewCount))
                .retrieve()
                .toBodilessEntity();
    }
}
