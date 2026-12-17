package com.techzone.orders.domain.port;

import java.time.Instant;

public interface OrderAccessTokenIssuer {
    String issueForOrder(Long orderId, Instant createdAt);
    boolean verify(String token, Long expectedOrderId);
}
