package com.techzone.computer.modules.order.event;

import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OrderEventHandler {

    public static final String PAYMENT_SUCCEEDED = "payment.succeeded";
    public static final String PAYMENT_FAILED = "payment.failed";
    public static final String PAYMENT_EXPIRED = "payment.expired";

    private final OrderService orderService;

    /**
     * Applies a successful capture. Failure/expiry events are deliberately
     * non-authoritative for the order aggregate because another payment
     * attempt may still be active until the order's own deadline.
     */
    public PaymentCaptureResult handle(String eventType, Map<String, Object> payload) {
        if (!PAYMENT_SUCCEEDED.equals(eventType)) {
            return null;
        }

        Long orderId = requiredLong(payload, "orderId");
        Long paymentTransactionId = requiredLong(payload, "paymentTransactionId");
        Instant providerPaidAt = optionalInstant(payload, "providerPaidAt");
        boolean refundRequired = Boolean.TRUE.equals(payload.get("refundRequired"));

        return orderService.applyPaymentCapture(
                orderId,
                new PaymentCaptureCommand(paymentTransactionId, providerPaidAt, refundRequired));
    }

    private Long requiredLong(Map<String, Object> payload, String key) {
        Long value = optionalLong(payload, key);
        if (value == null) {
            throw new IllegalArgumentException("Outbox event thiếu " + key);
        }
        return value;
    }

    private Long optionalLong(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Outbox event có " + key + " không hợp lệ", e);
        }
    }

    private Instant optionalInstant(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.toString());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Outbox event có " + key + " không hợp lệ", e);
        }
    }
}
