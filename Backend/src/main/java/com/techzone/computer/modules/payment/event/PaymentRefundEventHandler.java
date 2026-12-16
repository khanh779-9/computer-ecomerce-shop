package com.techzone.computer.modules.payment.event;

import com.techzone.computer.modules.payment.service.PaymentRefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class PaymentRefundEventHandler {

    public static final String PAYMENT_REFUND_REQUIRED = "payment.refund-required";

    private final PaymentRefundService paymentRefundService;

    public void handle(Map<String, Object> payload) {
        Long orderId = requiredLong(payload, "orderId");
        Long paymentTransactionId = optionalLong(payload, "paymentTransactionId");
        String reason = payload.get("reason") == null ? null : payload.get("reason").toString();
        paymentRefundService.requestRefund(orderId, paymentTransactionId, reason);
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
}
