package com.techzone.orders.infrastructure.security;

import com.techzone.orders.domain.port.OrderAccessTokenIssuer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/** Same deterministic guest token format as the monolith OrderAccessTokenService. */
@Component
public class HmacOrderAccessTokenIssuer implements OrderAccessTokenIssuer {

    private static final String VERSION = "v1";
    private static final Duration TTL = Duration.ofHours(24);

    private final byte[] secret;
    private final java.time.Clock clock = java.time.Clock.systemUTC();

    public HmacOrderAccessTokenIssuer(@Value("${JWT_SECRET}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String issueForOrder(Long orderId, Instant createdAt) {
        Instant expiry = (createdAt != null ? createdAt : clock.instant()).plus(TTL);
        String payload = VERSION + "." + orderId + "." + expiry.getEpochSecond();
        return payload + "." + sign(payload);
    }

    @Override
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
        if (orderId != expectedOrderId || expires <= clock.instant().getEpochSecond()) {
            return false;
        }
        String payload = parts[0] + "." + parts[1] + "." + parts[2];
        return MessageDigest.isEqual(
                sign(payload).getBytes(StandardCharsets.US_ASCII),
                parts[3].getBytes(StandardCharsets.US_ASCII));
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
