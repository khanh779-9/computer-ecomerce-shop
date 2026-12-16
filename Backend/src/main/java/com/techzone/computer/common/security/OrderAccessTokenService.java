package com.techzone.computer.common.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * Issues short-lived, signed access tokens for guest checkout. The token is
 * stateless and can be verified without trusting any client-provided order id.
 */
@Service
public class OrderAccessTokenService {

    private static final String VERSION = "v1";
    private static final long DEFAULT_TTL_SECONDS = 24 * 60 * 60L;

    private final byte[] secret;

    public OrderAccessTokenService(
            @Value("${JWT_SECRET}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String issue(Long orderId) {
        return issue(orderId, Instant.now().plusSeconds(DEFAULT_TTL_SECONDS));
    }

    /**
     * Issues a deterministic token for an order. Using the order creation time
     * as the expiry anchor makes an idempotent checkout replay return the same
     * bearer token instead of silently rotating it.
     */
    public String issueForOrder(Long orderId, Instant createdAt) {
        if (createdAt == null) {
            return issue(orderId);
        }
        return issue(orderId, createdAt.plusSeconds(DEFAULT_TTL_SECONDS));
    }

    public String issue(Long orderId, Instant expiresAt) {
        long expires = expiresAt.getEpochSecond();
        String payload = VERSION + "." + orderId + "." + expires;
        return payload + "." + sign(payload);
    }

    public boolean verify(String token, Long expectedOrderId) {
        if (token == null || expectedOrderId == null) {
            return false;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 4 || !VERSION.equals(parts[0])) {
            return false;
        }
        long orderId;
        long expires;
        try {
            orderId = Long.parseLong(parts[1]);
            expires = Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            return false;
        }
        if (orderId != expectedOrderId || expires <= Instant.now().getEpochSecond()) {
            return false;
        }
        String payload = parts[0] + "." + parts[1] + "." + parts[2];
        return MessageDigest.isEqual(
                sign(payload).getBytes(StandardCharsets.US_ASCII),
                parts[3].getBytes(StandardCharsets.US_ASCII)
        );
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Không thể ký token truy cập đơn hàng", e);
        }
    }
}
