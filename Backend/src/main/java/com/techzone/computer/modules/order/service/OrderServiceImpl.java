package com.techzone.computer.modules.order.service;

import com.techzone.computer.common.exception.IdempotencyConflictException;
import com.techzone.computer.common.idempotency.IdempotencyKeyPolicy;
import com.techzone.computer.modules.order.dto.CreateOrderRequest;
import com.techzone.computer.modules.order.dto.OrderItemRequest;
import com.techzone.computer.modules.order.dto.OrderCancellationResult;
import com.techzone.computer.modules.order.dto.OrderItemResponse;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.entity.Order;
import com.techzone.computer.modules.order.entity.OrderItem;
import com.techzone.computer.modules.order.entity.OrderStatus;
import com.techzone.computer.modules.order.repository.OrderItemRepository;
import com.techzone.computer.modules.order.repository.OrderRepository;
import com.techzone.computer.modules.order.util.OrderRequestHasher;
import com.techzone.computer.modules.order.util.OrderTotals;
import com.techzone.computer.modules.product.dto.ProductResponse;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import com.techzone.computer.modules.product.service.ProductService;
import com.techzone.computer.modules.voucher.dto.VoucherValidationResult;
import com.techzone.computer.modules.voucher.service.VoucherService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductService productService;
    private final VoucherService voucherService;
    private final PaymentTransactionRepository paymentTransactionRepository;

    @Value("${techzone.orders.payment-timeout-minutes:15}")
    private int paymentTimeoutMinutes = 15;

    public OrderServiceImpl(OrderRepository orderRepository, OrderItemRepository orderItemRepository,
                            ProductService productService, VoucherService voucherService,
                            PaymentTransactionRepository paymentTransactionRepository) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.productService = productService;
        this.voucherService = voucherService;
        this.paymentTransactionRepository = paymentTransactionRepository;
    }

    @Override
    @Transactional
    public OrderResponse createOrder(CreateOrderRequest req, Long userId) {
        return createOrder(req, userId, "legacy-" + UUID.randomUUID());
    }

    @Override
    @Transactional
    public OrderResponse createOrder(CreateOrderRequest req, Long userId, String idempotencyKey) {
        // This overload is retained for trusted/internal callers. Public guest
        // checkout must pass the opaque guest cart session so an idempotency
        // key cannot become a cross-guest credential.
        return createOrder(req, userId, idempotencyKey, null);
    }

    @Override
    @Transactional
    public OrderResponse createOrder(
            CreateOrderRequest req,
            Long userId,
            String idempotencyKey,
            String guestSessionId) {
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String requestHash = OrderRequestHasher.hash(req);
        String idempotencyOwner = resolveIdempotencyOwner(userId, guestSessionId, normalizedKey);

        // The advisory lock closes the check-then-insert race. The scoped unique
        // index remains the database-level safety net.
        orderRepository.acquireIdempotencyLock(idempotencyOwner + ":" + normalizedKey);
        Order existing = orderRepository
                .findByIdempotencyOwnerAndIdempotencyKey(idempotencyOwner, normalizedKey)
                .orElse(null);
        if (existing != null) {
            if (!requestHash.equals(existing.getRequestHash())) {
                throw new IdempotencyConflictException(
                        "Idempotency-Key đã được dùng với nội dung yêu cầu khác");
            }
            return toResponse(existing, existing.getItems());
        }

        Order order = new Order();
        order.setUserId(userId);
        order.setRecipientName(req.recipientName().trim());
        order.setPhone(req.phone().trim());
        order.setAddress(req.address().trim());
        order.setNote(req.note());
        order.setPaymentMethod(req.paymentMethod().trim());
        order.setStatus(OrderStatus.PENDING);
        order.setIdempotencyKey(normalizedKey);
        order.setIdempotencyOwner(idempotencyOwner);
        order.setRequestHash(requestHash);
        if (isVnpay(order.getPaymentMethod())) {
            order.setPaymentDeadlineAt(Instant.now().plusSeconds(paymentTimeoutMinutes * 60L));
        }

        long subtotal = 0L;
        Map<Long, Integer> quantities = aggregateItems(req.items());
        // Always lock product rows in id order. Two checkouts containing the
        // same products in different request order must not deadlock.
        for (Map.Entry<Long, Integer> entry : quantities.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .toList()) {
            ProductResponse product = productService.deductStock(entry.getKey(), entry.getValue());

            OrderItem item = new OrderItem();
            item.setProductId(product.id());
            item.setProductName(product.name());
            item.setUnitPrice(product.price());
            item.setQuantity(entry.getValue());

            order.addItem(item);
            try {
                long lineTotal = Math.multiplyExact(product.price(), entry.getValue());
                subtotal = Math.addExact(subtotal, lineTotal);
            } catch (ArithmeticException e) {
                throw new IllegalArgumentException("Tổng tiền đơn hàng vượt quá giới hạn cho phép");
            }
        }

        // Save once to obtain the order id required by the voucher reservation.
        Order saved = orderRepository.save(order);

        long discountAmount = 0L;
        boolean freeShip = false;
        if (req.voucherCode() != null && !req.voucherCode().isBlank()) {
            VoucherValidationResult voucher = voucherService.reserve(
                    req.voucherCode().trim(), subtotal, saved.getId(), userId);
            if (!voucher.isValid()) {
                throw new IllegalArgumentException(voucher.getMessage());
            }
            discountAmount = voucher.getDiscountAmount() != null ? voucher.getDiscountAmount() : 0L;
            freeShip = Boolean.TRUE.equals(voucher.getIsFreeShip());
            saved.setVoucherCode(voucher.getCode());
        }

        long shippingFee = freeShip ? 0L : OrderTotals.shippingFee(subtotal);
        long total = OrderTotals.calculate(subtotal, discountAmount, freeShip);

        saved.setSubtotal(subtotal);
        saved.setDiscountAmount(discountAmount);
        saved.setShippingFee(shippingFee);
        saved.setTotal(total);

        saved = orderRepository.save(saved);
        return toResponse(saved, saved.getItems());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> getAllOrders(Pageable pageable) {
        return toPage(orderRepository.findAllByDeletedAtIsNullOrderByCreatedAtDesc(pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> getMyOrders(Long userId, Pageable pageable) {
        return toPage(orderRepository.findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(userId, pageable));
    }

    @Override
    @Transactional
    public OrderResponse getOrderForPayment(Long id) {
        Order order = findForUpdate(id);
        return toResponse(order, order.getItems());
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long id, Long viewerUserId, boolean isAdmin, String phone) {
        Order order = orderRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn hàng ID: " + id));
        boolean isOwner = viewerUserId != null && viewerUserId.equals(order.getUserId());
        boolean phoneMatches = phone != null && !phone.isBlank() && phone.trim().equals(order.getPhone());
        if (!isOwner && !isAdmin && !phoneMatches) {
            throw new NoSuchElementException("Không tìm thấy đơn hàng ID: " + id);
        }
        return toResponse(order, order.getItems());
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long id) {
        Order order = orderRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn hàng ID: " + id));
        return toResponse(order, order.getItems());
    }

    @Override
    @Transactional
    public OrderResponse updateOrderStatus(Long id, String status) {
        Order order = findForUpdate(id);
        OrderStatus statusEnum = parseStatus(status);
        transition(order, statusEnum);
        return toResponse(orderRepository.save(order), order.getItems());
    }

    @Override
    @Transactional
    public PaymentCaptureResult applyPaymentCapture(
            Long orderId,
            PaymentCaptureCommand command) {
        if (command == null || command.paymentTransactionId() == null) {
            throw new IllegalArgumentException("Thiếu giao dịch thanh toán để xác nhận capture");
        }

        Order order = findForUpdate(orderId);
        Long acceptedTransactionId = order.getCapturedPaymentTransactionId();
        boolean replayOfAcceptedCapture = acceptedTransactionId != null
                && acceptedTransactionId.equals(command.paymentTransactionId());
        if (acceptedTransactionId != null && !replayOfAcceptedCapture) {
            // A second capture is real money, but it is not the accepted payment
            // for this order. The caller must create a refund work item.
            return new PaymentCaptureResult(
                    toResponse(order, order.getItems()),
                    PaymentCaptureResult.PaymentCaptureDisposition.DUPLICATE_CAPTURE
            );
        }

        if (replayOfAcceptedCapture) {
            // Replaying the accepted capture must not reinterpret it using the
            // projection time. Otherwise a delayed event after the deadline
            // could downgrade a valid payment and request a false refund.
            if (order.getStatus() == OrderStatus.REFUND_REQUIRED) {
                return new PaymentCaptureResult(
                        toResponse(order, order.getItems()),
                        PaymentCaptureResult.PaymentCaptureDisposition.REFUND_REQUIRED
                );
            }
            if (order.getStatus() == OrderStatus.CANCELLED) {
                order.setStatus(OrderStatus.REFUND_REQUIRED);
                Order saved = orderRepository.save(order);
                return new PaymentCaptureResult(
                        toResponse(saved, saved.getItems()),
                        PaymentCaptureResult.PaymentCaptureDisposition.REFUND_REQUIRED
                );
            }
            if (order.getStatus() == OrderStatus.PAID
                    || order.getStatus() == OrderStatus.SHIPPING
                    || order.getStatus() == OrderStatus.DELIVERED) {
                return new PaymentCaptureResult(
                        toResponse(order, order.getItems()),
                        PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED
                );
            }
        }

        Instant paidAt = command.providerPaidAt() == null
                ? Instant.now()
                : command.providerPaidAt();
        boolean lateCapture = order.getPaymentDeadlineAt() != null
                && paidAt.isAfter(order.getPaymentDeadlineAt());
        boolean alreadyRequiresRefund = command.refundRequired()
                || lateCapture
                || order.getStatus() == OrderStatus.CANCELLED
                || order.getStatus() == OrderStatus.REFUND_REQUIRED;

        if (alreadyRequiresRefund) {
            order.setStatus(OrderStatus.REFUND_REQUIRED);
            Order saved = orderRepository.save(order);
            return new PaymentCaptureResult(
                    toResponse(saved, saved.getItems()),
                    PaymentCaptureResult.PaymentCaptureDisposition.REFUND_REQUIRED
            );
        }

        if (order.getStatus() == OrderStatus.PENDING
                || order.getStatus() == OrderStatus.CONFIRMED) {
            order.setCapturedPaymentTransactionId(command.paymentTransactionId());
            order.setStatus(OrderStatus.PAID);
            voucherService.markUsed(order.getId());
        } else if (order.getStatus() == OrderStatus.PAID
                || order.getStatus() == OrderStatus.SHIPPING
                || order.getStatus() == OrderStatus.DELIVERED) {
            // Legacy orders may already be paid without an accepted transaction
            // link. A verified capture can safely repair that missing link.
            order.setCapturedPaymentTransactionId(command.paymentTransactionId());
        } else {
            throw new IllegalStateException(
                    "Không thể áp dụng thanh toán cho đơn hàng ở trạng thái " + order.getStatus());
        }

        Order saved = orderRepository.save(order);
        return new PaymentCaptureResult(
                toResponse(saved, saved.getItems()),
                PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED
        );
    }

    @Override
    @Transactional
    public OrderResponse confirmPayment(Long id) {
        Order order = findForUpdate(id);
        if (order.getStatus() == OrderStatus.PAID || order.getStatus() == OrderStatus.REFUND_REQUIRED) {
            return toResponse(order, order.getItems());
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            // The provider confirmed money after local expiry/cancellation. Keep
            // the financial trail visible and require an explicit refund flow.
            order.setStatus(OrderStatus.REFUND_REQUIRED);
            return toResponse(orderRepository.save(order), order.getItems());
        }
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new IllegalStateException(
                    "Không thể xác nhận thanh toán cho đơn hàng ở trạng thái " + order.getStatus());
        }
        order.setStatus(OrderStatus.PAID);
        voucherService.markUsed(order.getId());
        return toResponse(orderRepository.save(order), order.getItems());
    }

    @Override
    @Transactional
    public OrderResponse cancelUnpaidOrder(Long id, String reason) {
        return cancelUnpaidOrderInternal(id, reason).order();
    }

    @Override
    @Transactional
    public OrderCancellationResult cancelUnpaidOrderWithResult(Long id, String reason) {
        return cancelUnpaidOrderInternal(id, reason);
    }

    private OrderCancellationResult cancelUnpaidOrderInternal(Long id, String reason) {
        Order order = findForUpdate(id);
        if (order.getStatus() == OrderStatus.CANCELLED
                || order.getStatus() == OrderStatus.PAID
                || order.getStatus() == OrderStatus.SHIPPING
                || order.getStatus() == OrderStatus.DELIVERED
                || order.getStatus() == OrderStatus.REFUND_REQUIRED) {
            return new OrderCancellationResult(toResponse(order, order.getItems()), false);
        }

        // The order lock is always acquired before the payment ledger lock.
        // If a capture committed before this cancellation acquired the order
        // row, reconcile the order as paid instead of releasing paid stock.
        PaymentTransaction captured = paymentTransactionRepository
                .findAllByOrderIdAndStatusIn(
                        order.getId(),
                        List.of(PaymentTransactionStatus.SUCCEEDED))
                .stream()
                .findFirst()
                .orElse(null);
        if (captured != null) {
            order.setCapturedPaymentTransactionId(captured.getId());
            order.setStatus(OrderStatus.PAID);
            voucherService.markUsed(order.getId());
            Order saved = orderRepository.save(order);
            return new OrderCancellationResult(toResponse(saved, saved.getItems()), false);
        }

        order.setStatus(OrderStatus.CANCELLED);
        compensate(order);
        Order saved = orderRepository.save(order);
        return new OrderCancellationResult(toResponse(saved, saved.getItems()), true);
    }

    @Override
    @Transactional
    public void deleteOrder(Long id) {
        Order order = findForUpdate(id);
        if (!OrderStatus.CANCELLED.equals(order.getStatus())) {
            throw new IllegalStateException(
                    "Chỉ có thể xóa đơn hàng đã ở trạng thái CANCELLED. Hãy hủy đơn trước khi xóa.");
        }
        // Legacy cancelled orders may predate automatic compensation.
        compensate(order);
        order.setDeletedAt(Instant.now());
        orderRepository.save(order);
    }

    private Order findForUpdate(Long id) {
        return orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn hàng ID: " + id));
    }

    private void transition(Order order, OrderStatus target) {
        OrderStatus current = order.getStatus();
        if (current == target) {
            return;
        }
        if (!isAllowedTransition(current, target)) {
            throw new IllegalStateException(
                    "Không thể chuyển trạng thái đơn hàng từ " + current + " sang " + target);
        }

        order.setStatus(target);
        if (target == OrderStatus.CANCELLED) {
            compensate(order);
        } else if (target == OrderStatus.PAID
                || (target == OrderStatus.CONFIRMED && isCod(order.getPaymentMethod()))) {
            voucherService.markUsed(order.getId());
        }
    }

    private boolean isAllowedTransition(OrderStatus current, OrderStatus target) {
        return switch (current) {
            case PENDING -> target == OrderStatus.CONFIRMED
                    || target == OrderStatus.PAID
                    || target == OrderStatus.CANCELLED;
            case CONFIRMED -> target == OrderStatus.PAID
                    || target == OrderStatus.SHIPPING
                    || target == OrderStatus.CANCELLED;
            case PAID -> target == OrderStatus.SHIPPING;
            case SHIPPING -> target == OrderStatus.DELIVERED;
            case DELIVERED, CANCELLED, REFUND_REQUIRED -> false;
        };
    }

    /** Restore inventory and release a voucher at most once. */
    private void compensate(Order order) {
        if (order.getStockRestoredAt() != null) {
            return;
        }

        List<OrderItem> itemsToCompensate = order.getItems().stream()
                .sorted(java.util.Comparator.comparing(
                        OrderItem::getProductId,
                        java.util.Comparator.nullsLast(Long::compareTo)))
                .toList();
        for (OrderItem item : itemsToCompensate) {
            if (item.getStockCompensationStatus() != null) {
                continue;
            }
            if (item.getProductId() == null) {
                item.setStockCompensationStatus("MISSING_PRODUCT");
                item.setStockCompensationError("Sản phẩm đã bị xóa khỏi danh mục");
                item.setStockRestoredAt(Instant.now());
                continue;
            }

            try {
                productService.restoreStock(item.getProductId(), item.getQuantity());
                item.setStockCompensationStatus("RESTORED");
                item.setStockRestoredAt(Instant.now());
                item.setStockCompensationError(null);
            } catch (NoSuchElementException e) {
                // A legacy hard-deleted product must not prevent cancellation or
                // voucher release. Keep an explicit audit marker instead.
                item.setStockCompensationStatus("MISSING_PRODUCT");
                item.setStockCompensationError("Không tìm thấy sản phẩm để hoàn tồn kho");
                item.setStockRestoredAt(Instant.now());
            }
        }
        order.setStockRestoredAt(Instant.now());
        voucherService.release(order.getId());
    }

    private Map<Long, Integer> aggregateItems(List<OrderItemRequest> items) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (OrderItemRequest item : items) {
            if (item.productId() == null || item.quantity() == null || item.quantity() <= 0) {
                throw new IllegalArgumentException("Sản phẩm và số lượng không hợp lệ");
            }
            int currentQuantity = quantities.getOrDefault(item.productId(), 0);
            try {
                quantities.put(item.productId(), Math.addExact(currentQuantity, item.quantity()));
            } catch (ArithmeticException e) {
                throw new IllegalArgumentException("Tổng số lượng đặt hàng vượt quá giới hạn cho phép");
            }
        }
        return quantities;
    }

    private String normalizeIdempotencyKey(String idempotencyKey) {
        return IdempotencyKeyPolicy.normalize(idempotencyKey, "checkout");
    }

    private String resolveIdempotencyOwner(
            Long userId,
            String guestSessionId,
            String normalizedKey) {
        if (userId != null) {
            return "customer:" + userId;
        }
        if (guestSessionId != null && !guestSessionId.isBlank()) {
            return "guest:" + guestSessionId.trim();
        }
        // Trusted legacy/internal callers do not have a guest cart identity.
        // Keep their historical global-key behavior isolated behind this prefix.
        return "legacy:" + normalizedKey;
    }

    private OrderStatus parseStatus(String status) {
        try {
            return OrderStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ: " + status);
        }
    }

    private boolean isVnpay(String paymentMethod) {
        return paymentMethod != null && paymentMethod.toLowerCase().contains("vnpay");
    }

    private boolean isCod(String paymentMethod) {
        return paymentMethod != null && paymentMethod.toUpperCase().contains("COD");
    }

    private Page<OrderResponse> toPage(Page<Order> page) {
        List<Long> orderIds = page.map(Order::getId).getContent();
        Map<Long, List<OrderItem>> itemsByOrderId = orderItemRepository.findByOrder_IdIn(orderIds)
                .stream()
                .collect(Collectors.groupingBy(i -> i.getOrder().getId()));
        return page.map(order -> toResponse(order, itemsByOrderId.getOrDefault(order.getId(), List.of())));
    }

    private long safeLineTotal(OrderItem item) {
        try {
            return Math.multiplyExact(item.getUnitPrice(), item.getQuantity());
        } catch (ArithmeticException e) {
            throw new IllegalStateException("Tổng tiền của một sản phẩm vượt quá giới hạn cho phép");
        }
    }

    private OrderResponse toResponse(Order order, List<OrderItem> items) {
        List<OrderItemResponse> itemResponses = items.stream()
                .map(i -> new OrderItemResponse(
                        i.getId(),
                        i.getProductId(),
                        i.getProductName(),
                        i.getUnitPrice(),
                        i.getQuantity(),
                        safeLineTotal(i)
                ))
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getStatus().name(),
                order.getPaymentMethod(),
                order.getRecipientName(),
                order.getPhone(),
                order.getAddress(),
                order.getNote(),
                order.getVoucherCode(),
                order.getDiscountAmount(),
                order.getSubtotal(),
                order.getShippingFee(),
                order.getTotal(),
                order.getCreatedAt(),
                itemResponses,
                null,
                order.getPaymentDeadlineAt()
        );
    }
}
