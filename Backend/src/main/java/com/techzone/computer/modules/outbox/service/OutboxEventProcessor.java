package com.techzone.computer.modules.outbox.service;

import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.event.OrderEventHandler;
import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import com.techzone.computer.modules.payment.event.PaymentRefundEventHandler;
import com.techzone.computer.modules.payment.service.PaymentRefundService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxEventProcessor {

    private static final int MAX_ATTEMPTS = 10;

    private final OutboxEventRepository outboxEventRepository;
    private final OrderEventHandler orderEventHandler;
    private final PaymentRefundEventHandler paymentRefundEventHandler;
    private final PaymentRefundService paymentRefundService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean process(Long eventId, String claimToken) {
        OutboxEvent event = outboxEventRepository.findByIdForUpdate(eventId).orElse(null);
        if (!ownsClaim(event, claimToken)) {
            return false;
        }
        if (event.getDeliveryScope() != OutboxDeliveryScope.INTERNAL) {
            throw new IllegalStateException(
                    "Outbox event không thuộc INTERNAL delivery scope: " + eventId);
        }

        switch (event.getEventType()) {
            case OrderEventHandler.PAYMENT_SUCCEEDED -> processOrderEvent(event);
            case OrderEventHandler.PAYMENT_FAILED,
                 OrderEventHandler.PAYMENT_EXPIRED -> {
                // One attempt failing does not cancel the order aggregate.
                // The order deadline remains the authoritative expiry signal.
            }
            case PaymentRefundEventHandler.PAYMENT_REFUND_REQUIRED ->
                    paymentRefundEventHandler.handle(event.getPayload());
            default -> throw new IllegalArgumentException(
                    "Unsupported outbox event: " + event.getEventType());
        }

        event.setStatus(OutboxEventStatus.PUBLISHED);
        event.setPublishedAt(Instant.now());
        event.setLastError(null);
        event.setLockedAt(null);
        event.setLockedBy(null);
        outboxEventRepository.save(event);
        return true;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markFailed(Long eventId, String claimToken, Exception error) {
        OutboxEvent event = outboxEventRepository.findByIdForUpdate(eventId).orElse(null);
        if (!ownsClaim(event, claimToken)) {
            return false;
        }

        int attempts = event.getAttempts() == null ? 1 : event.getAttempts() + 1;
        event.setAttempts(attempts);
        event.setLastError(truncate(error.getMessage()));
        event.setLockedAt(null);
        event.setLockedBy(null);

        if (attempts >= MAX_ATTEMPTS && !isPaymentCritical(event.getEventType())) {
            event.setStatus(OutboxEventStatus.FAILED);
        } else {
            long delaySeconds = Math.min(300L, 1L << Math.min(attempts, 8));
            event.setStatus(OutboxEventStatus.PENDING);
            event.setAvailableAt(Instant.now().plus(delaySeconds, ChronoUnit.SECONDS));
        }
        outboxEventRepository.save(event);
        return true;
    }

    private boolean ownsClaim(OutboxEvent event, String claimToken) {
        return event != null
                && event.getStatus() == OutboxEventStatus.PROCESSING
                && claimToken != null
                && Objects.equals(event.getLockedBy(), claimToken);
    }

    private void processOrderEvent(OutboxEvent event) {
        PaymentCaptureResult result = orderEventHandler.handle(event.getEventType(), event.getPayload());
        if (result == null
                || result.disposition() == PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED) {
            return;
        }

        Long orderId = requiredLong(event.getPayload(), "orderId");
        Long transactionId = requiredLong(event.getPayload(), "paymentTransactionId");
        paymentRefundService.requestRefund(
                orderId,
                transactionId,
                result.disposition()
                        == PaymentCaptureResult.PaymentCaptureDisposition.DUPLICATE_CAPTURE
                        ? "duplicate-payment-capture"
                        : "payment-confirmed-after-order-expiry");
    }

    private Long requiredLong(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value != null) {
            try {
                return Long.parseLong(value.toString());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        throw new IllegalArgumentException("Outbox event thiếu " + key);
    }

    private boolean isPaymentCritical(String eventType) {
        return eventType != null && eventType.startsWith("payment.");
    }

    private String truncate(String message) {
        if (message == null) {
            return "Unknown error";
        }
        return message.length() > 2000 ? message.substring(0, 2000) : message;
    }
}
