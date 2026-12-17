package com.techzone.orders.interfaces.rest;

import com.techzone.orders.application.OrderService;
import com.techzone.orders.domain.model.Order;
import com.techzone.orders.domain.model.PaymentCaptureResult;
import com.techzone.orders.domain.port.OrderAccessTokenIssuer;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.NoSuchElementException;

/** Internal payment contract consumed by the Payment service. */
@RestController
@RequestMapping("/api/orders/v1/internal/orders")
public class InternalPaymentController {

    private final OrderService orderService;
    private final OrderAccessTokenIssuer accessTokenIssuer;

    public InternalPaymentController(
            OrderService orderService,
            OrderAccessTokenIssuer accessTokenIssuer
    ) {
        this.orderService = orderService;
        this.accessTokenIssuer = accessTokenIssuer;
    }

    @GetMapping("/{id}/payment-view")
    public OrderPaymentView paymentView(
            @PathVariable Long id,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) String accessToken
    ) {
        Order order = orderService.getOrderById(id);
        if (customerId != null) {
            if (!customerId.equals(order.customerId())) {
                throw new NoSuchElementException("Không tìm thấy đơn hàng ID: " + id);
            }
        } else if (accessToken != null && !accessToken.isBlank()) {
            if (!accessTokenIssuer.verify(accessToken, id)) {
                throw new NoSuchElementException("Không tìm thấy đơn hàng ID: " + id);
            }
        }
        return new OrderPaymentView(
                order.id(),
                order.customerId(),
                order.status().name(),
                order.paymentMethod(),
                order.total(),
                order.paymentDeadlineAt());
    }

    @PostMapping("/{id}/payment-capture")
    public CaptureResponse capture(
            @PathVariable Long id,
            @RequestBody CaptureRequest request
    ) {
        PaymentCaptureResult result = orderService.applyPaymentCapture(
                id,
                request.paymentTransactionId(),
                request.providerPaidAt(),
                request.previouslyRefundRequired());
        return new CaptureResponse(result.order().id(), result.order().status().name(),
                result.disposition());
    }

    public record OrderPaymentView(
            Long id,
            Long customerId,
            String status,
            String paymentMethod,
            Long total,
            Instant paymentDeadlineAt
    ) {
    }

    public record CaptureRequest(
            Long paymentTransactionId,
            Instant providerPaidAt,
            boolean previouslyRefundRequired
    ) {
    }

    public record CaptureResponse(Long orderId, String status, String disposition) {
    }
}
