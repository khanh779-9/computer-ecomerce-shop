package com.techzone.computer.modules.order.service;

import com.techzone.computer.modules.order.dto.CreateOrderRequest;
import com.techzone.computer.modules.order.dto.OrderCancellationResult;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface OrderService {
    OrderResponse createOrder(CreateOrderRequest req, Long userId);
    OrderResponse createOrder(CreateOrderRequest req, Long userId, String idempotencyKey);

    /**
     * Creates an order with idempotency scoped to an authenticated customer or
     * an opaque guest cart session.
     */
    OrderResponse createOrder(
            CreateOrderRequest req,
            Long userId,
            String idempotencyKey,
            String guestSessionId);
    Page<OrderResponse> getAllOrders(Pageable pageable);
    Page<OrderResponse> getMyOrders(Long userId, Pageable pageable);
    /**
     * Loads an order for trusted internal integrations such as payment callbacks.
     * Unlike the HTTP-facing overload, this method does not apply viewer access checks.
     */
    OrderResponse getOrderById(Long id);
    OrderResponse getOrderById(Long id, Long viewerUserId, boolean isAdmin, String phone);

    /**
     * Loads and locks an order for payment-session creation. Authorization must
     * be checked before calling this trusted internal method.
     */
    OrderResponse getOrderForPayment(Long id);

    OrderResponse updateOrderStatus(Long id, String status);

    /**
     * Applies a verified provider capture while holding the order row lock.
     * The method is idempotent and distinguishes an accepted capture from a
     * duplicate capture that must be refunded.
     */
    PaymentCaptureResult applyPaymentCapture(Long orderId, PaymentCaptureCommand command);

    /** Apply a verified provider success exactly once. */
    OrderResponse confirmPayment(Long id);

    /** Cancel an unpaid order and compensate stock/voucher exactly once. */
    OrderResponse cancelUnpaidOrder(Long id, String reason);

    /**
     * Cancel an unpaid order and report whether this invocation performed the
     * transition. Callers that publish follow-up events must only publish when
     * {@code cancelledNow} is true.
     */
    OrderCancellationResult cancelUnpaidOrderWithResult(Long id, String reason);

    /**
     * [Admin] Soft-delete an already cancelled order. Financial and inventory
     * records are retained for audit and reconciliation.
     */
    void deleteOrder(Long id);
}
