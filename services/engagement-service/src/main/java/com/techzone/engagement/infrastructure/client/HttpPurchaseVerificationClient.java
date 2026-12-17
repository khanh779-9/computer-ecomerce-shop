package com.techzone.engagement.infrastructure.client;

import com.techzone.engagement.domain.port.PurchaseVerificationPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Service-to-service adapter over order-service internal endpoints. */
@Component
public class HttpPurchaseVerificationClient implements PurchaseVerificationPort {

    private static final String INTERNAL_HEADER = "X-Internal-Token";

    private final RestClient client;
    private final String internalToken;

    public HttpPurchaseVerificationClient(
            @Value("${techzone.engagement.order-base-url:http://localhost:8084}") String baseUrl,
            @Value("${techzone.engagement.internal-api-key:}") String internalToken
    ) {
        this.client = RestClient.create(baseUrl);
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    @Override
    public boolean hasPurchased(Long customerId, Long productId, Long orderId) {
        if (customerId == null || productId == null) {
            return false;
        }
        try {
            PurchaseCheck check = client.get()
                    .uri(uri -> {
                        uri.path("/api/orders/v1/internal/purchases")
                                .queryParam("customerId", customerId)
                                .queryParam("productId", productId);
                        if (orderId != null) {
                            uri.queryParam("orderId", orderId);
                        }
                        return uri.build();
                    })
                    .header(INTERNAL_HEADER, internalToken)
                    .retrieve()
                    .body(PurchaseCheck.class);
            return check != null && check.verified();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override
    public boolean orderContainsProduct(Long orderId, Long productId) {
        if (orderId == null || productId == null) {
            return false;
        }
        try {
            PurchaseCheck check = client.get()
                    .uri(uri -> uri.path("/api/orders/v1/internal/orders/{orderId}/contains")
                            .queryParam("productId", productId)
                            .build(orderId))
                    .header(INTERNAL_HEADER, internalToken)
                    .retrieve()
                    .body(PurchaseCheck.class);
            return check != null && check.verified();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private record PurchaseCheck(boolean verified) {
    }
}
