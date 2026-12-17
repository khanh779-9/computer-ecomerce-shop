package com.techzone.orders.application;

import com.techzone.orders.domain.exception.IdempotencyConflictException;
import com.techzone.orders.domain.exception.OrderNotFoundException;
import com.techzone.orders.domain.model.CancellationResult;
import com.techzone.orders.domain.model.InventoryItem;
import com.techzone.orders.domain.model.Order;
import com.techzone.orders.domain.model.OrderItem;
import com.techzone.orders.domain.model.OrderStatus;
import com.techzone.orders.domain.model.PageResult;
import com.techzone.orders.domain.model.PaymentCaptureResult;
import com.techzone.orders.domain.model.VoucherReservation;
import com.techzone.orders.domain.port.TransactionRunner;
import com.techzone.orders.domain.port.VoucherReservationPort;
import com.techzone.orders.domain.repository.InventoryRepository;
import com.techzone.orders.domain.repository.OrderRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class OrderService {

    private final OrderRepository orderRepository;
    private final InventoryRepository inventoryRepository;
    private final VoucherReservationPort voucherPort;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final int paymentTimeoutMinutes;

    public OrderService(
            OrderRepository orderRepository,
            InventoryRepository inventoryRepository,
            VoucherReservationPort voucherPort,
            TransactionRunner transactions,
            Clock clock,
            int paymentTimeoutMinutes
    ) {
        this.orderRepository = orderRepository;
        this.inventoryRepository = inventoryRepository;
        this.voucherPort = voucherPort;
        this.transactions = transactions;
        this.clock = clock;
        this.paymentTimeoutMinutes = paymentTimeoutMinutes;
    }

    public Order createOrder(
            CreateOrderCommand command,
            Long customerId,
            String idempotencyKey,
            String guestSessionId
    ) {
        String normalizedKey = IdempotencyKeys.normalize(idempotencyKey);
        String requestHash = OrderRequestHasher.hash(command);
        String owner = resolveOwner(customerId, guestSessionId, normalizedKey);

        return transactions.inTransaction(() -> {
            orderRepository.acquireIdempotencyLock(owner + ":" + normalizedKey);
            Order existing = orderRepository
                    .findByIdempotencyOwnerAndKey(owner, normalizedKey)
                    .orElse(null);
            if (existing != null) {
                if (!requestHash.equals(existing.requestHash())) {
                    throw new IdempotencyConflictException(
                            "Idempotency-Key đã được dùng với nội dung yêu cầu khác");
                }
                return existing;
            }

            Instant now = clock.instant();
            Map<Long, Integer> quantities = aggregateItems(command.items());

            List<OrderItem> items = new ArrayList<>();
            long subtotal = 0L;
            // Lock inventory rows in ascending product id order to avoid deadlocks.
            for (Map.Entry<Long, Integer> entry : quantities.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .toList()) {
                InventoryItem inventory = inventoryRepository.deductStock(entry.getKey(), entry.getValue());
                items.add(OrderItem.newItem(inventory.productId(), inventory.name(), inventory.price(), entry.getValue()));
                try {
                    subtotal = Math.addExact(subtotal,
                            Math.multiplyExact(inventory.price(), entry.getValue()));
                } catch (ArithmeticException e) {
                    throw new IllegalArgumentException("Tổng tiền đơn hàng vượt quá giới hạn cho phép");
                }
            }

            Order order = new Order(
                    null,
                    customerId,
                    OrderStatus.PENDING,
                    command.paymentMethod().trim(),
                    command.recipientName().trim(),
                    command.phone().trim(),
                    command.address().trim(),
                    command.note(),
                    null,
                    0L,
                    subtotal,
                    0L,
                    subtotal,
                    normalizedKey,
                    owner,
                    requestHash,
                    null,
                    isVnpay(command.paymentMethod())
                            ? now.plusSeconds(paymentTimeoutMinutes * 60L)
                            : null,
                    null,
                    0L,
                    null,
                    now,
                    now,
                    items
            );
            Order saved = orderRepository.insert(order);

            long discountAmount = 0L;
            boolean freeShip = false;
            String voucherCode = null;
            if (command.voucherCode() != null && !command.voucherCode().isBlank()) {
                VoucherReservation reservation = voucherPort.reserve(
                        command.voucherCode().trim(), subtotal, saved.id(), customerId);
                discountAmount = reservation.discountAmount() != null ? reservation.discountAmount() : 0L;
                freeShip = reservation.freeShip();
                voucherCode = reservation.code();
            }

            long shippingFee = freeShip ? 0L : OrderTotals.shippingFee(subtotal);
            long total = OrderTotals.calculate(subtotal, discountAmount, freeShip);
            Order priced = saved.withTotals(voucherCode, discountAmount, shippingFee, total, now);
            orderRepository.update(priced);
            return priced;
        });
    }

    public PageResult<Order> getAllOrders(int page, int size) {
        return orderRepository.findPage(null, page, size);
    }

    public PageResult<Order> getMyOrders(Long customerId, int page, int size) {
        return orderRepository.findPage(customerId, page, size);
    }

    public Order getOrderById(Long id) {
        return orderRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng ID: " + id));
    }

    public Order updateOrderStatus(Long id, OrderStatus target) {
        return transactions.inTransaction(() -> {
            Instant now = clock.instant();
            Order order = findForUpdate(id);
            if (order.status() == target) {
                return order;
            }
            if (!isAllowedTransition(order.status(), target)) {
                throw new IllegalStateException(
                        "Không thể chuyển trạng thái đơn hàng từ " + order.status() + " sang " + target);
            }
            Order updated = order.withStatus(target, now);
            if (target == OrderStatus.CANCELLED) {
                updated = compensate(updated, now);
            } else if (target == OrderStatus.PAID
                    || (target == OrderStatus.CONFIRMED && isCod(order.paymentMethod()))) {
                voucherPort.markUsed(order.id());
            }
            orderRepository.update(updated);
            return updated;
        });
    }

    public CancellationResult cancelUnpaidOrder(Long id, String reason) {
        return transactions.inTransaction(() -> {
            Instant now = clock.instant();
            Order order = findForUpdate(id);
            if (order.status() == OrderStatus.CANCELLED
                    || order.status() == OrderStatus.PAID
                    || order.status() == OrderStatus.SHIPPING
                    || order.status() == OrderStatus.DELIVERED
                    || order.status() == OrderStatus.REFUND_REQUIRED) {
                return new CancellationResult(order, false);
            }
            if (order.capturedPaymentTransactionId() != null) {
                Order paid = order.withStatus(OrderStatus.PAID, now);
                voucherPort.markUsed(order.id());
                orderRepository.update(paid);
                return new CancellationResult(paid, false);
            }
            Order cancelled = compensate(order.withStatus(OrderStatus.CANCELLED, now), now);
            orderRepository.update(cancelled);
            return new CancellationResult(cancelled, true);
        });
    }

    public void deleteOrder(Long id) {
        transactions.inTransaction(() -> {
            Instant now = clock.instant();
            Order order = findForUpdate(id);
            if (order.status() != OrderStatus.CANCELLED) {
                throw new IllegalStateException(
                        "Chỉ có thể xóa đơn hàng đã ở trạng thái CANCELLED. Hãy hủy đơn trước khi xóa.");
            }
            Order compensated = compensate(order, now);
            orderRepository.update(compensated.withDeletedAt(now, now));
            return null;
        });
    }

    public PaymentCaptureResult applyPaymentCapture(
            Long orderId,
            Long paymentTransactionId,
            Instant providerPaidAt,
            boolean previouslyRefundRequired
    ) {
        if (paymentTransactionId == null) {
            throw new IllegalArgumentException("Thiếu giao dịch thanh toán để xác nhận capture");
        }
        return transactions.inTransaction(() -> {
            Instant now = clock.instant();
            Order order = findForUpdate(orderId);
            Long acceptedTransactionId = order.capturedPaymentTransactionId();
            boolean replayOfAccepted = acceptedTransactionId != null
                    && acceptedTransactionId.equals(paymentTransactionId);
            if (acceptedTransactionId != null && !replayOfAccepted) {
                return new PaymentCaptureResult(order, PaymentCaptureResult.DUPLICATE_CAPTURE);
            }
            if (replayOfAccepted) {
                if (order.status() == OrderStatus.REFUND_REQUIRED) {
                    return new PaymentCaptureResult(order, PaymentCaptureResult.REFUND_REQUIRED);
                }
                if (order.status() == OrderStatus.CANCELLED) {
                    Order updated = order.withStatus(OrderStatus.REFUND_REQUIRED, now);
                    orderRepository.update(updated);
                    return new PaymentCaptureResult(updated, PaymentCaptureResult.REFUND_REQUIRED);
                }
                if (order.status() == OrderStatus.PAID
                        || order.status() == OrderStatus.SHIPPING
                        || order.status() == OrderStatus.DELIVERED) {
                    return new PaymentCaptureResult(order, PaymentCaptureResult.ACCEPTED);
                }
            }

            Instant paidAt = providerPaidAt == null ? now : providerPaidAt;
            boolean lateCapture = order.paymentDeadlineAt() != null
                    && paidAt.isAfter(order.paymentDeadlineAt());
            boolean requiresRefund = previouslyRefundRequired
                    || lateCapture
                    || order.status() == OrderStatus.CANCELLED
                    || order.status() == OrderStatus.REFUND_REQUIRED;
            if (requiresRefund) {
                Order updated = order.status() == OrderStatus.REFUND_REQUIRED
                        ? order
                        : order.withStatus(OrderStatus.REFUND_REQUIRED, now);
                if (updated != order) {
                    orderRepository.update(updated);
                }
                return new PaymentCaptureResult(updated, PaymentCaptureResult.REFUND_REQUIRED);
            }

            Order updated;
            if (order.status() == OrderStatus.PENDING || order.status() == OrderStatus.CONFIRMED) {
                updated = order.withCapturedPayment(paymentTransactionId, OrderStatus.PAID, now);
                voucherPort.markUsed(order.id());
            } else if (order.status() == OrderStatus.PAID
                    || order.status() == OrderStatus.SHIPPING
                    || order.status() == OrderStatus.DELIVERED) {
                updated = order.withCapturedPayment(paymentTransactionId, order.status(), now);
            } else {
                throw new IllegalStateException(
                        "Không thể áp dụng thanh toán cho đơn hàng ở trạng thái " + order.status());
            }
            orderRepository.update(updated);
            return new PaymentCaptureResult(updated, PaymentCaptureResult.ACCEPTED);
        });
    }

    private Order findForUpdate(Long id) {
        return orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng ID: " + id));
    }

    private Order compensate(Order order, Instant now) {
        if (order.stockRestoredAt() != null) {
            return order;
        }
        List<OrderItem> items = order.items().stream()
                .sorted(Comparator.comparing(OrderItem::productId, Comparator.nullsLast(Long::compareTo)))
                .toList();
        List<OrderItem> compensated = new ArrayList<>();
        for (OrderItem item : items) {
            if (item.stockCompensationStatus() != null) {
                compensated.add(item);
                continue;
            }
            if (item.productId() == null) {
                compensated.add(item.compensated(
                        "MISSING_PRODUCT", "Sản phẩm đã bị xóa khỏi danh mục", now));
                continue;
            }
            try {
                inventoryRepository.restoreStock(item.productId(), item.quantity());
                compensated.add(item.compensated("RESTORED", null, now));
            } catch (IllegalArgumentException | java.util.NoSuchElementException e) {
                compensated.add(item.compensated(
                        "MISSING_PRODUCT", "Không tìm thấy sản phẩm để hoàn tồn kho", now));
            }
        }
        voucherPort.release(order.id());
        return order.withCompensation(now, compensated, now);
    }

    private Map<Long, Integer> aggregateItems(List<CreateOrderCommand.OrderItemCommand> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Đơn hàng phải có ít nhất một sản phẩm");
        }
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (CreateOrderCommand.OrderItemCommand item : items) {
            if (item.productId() == null || item.quantity() == null || item.quantity() <= 0) {
                throw new IllegalArgumentException("Sản phẩm và số lượng không hợp lệ");
            }
            int current = quantities.getOrDefault(item.productId(), 0);
            try {
                quantities.put(item.productId(), Math.addExact(current, item.quantity()));
            } catch (ArithmeticException e) {
                throw new IllegalArgumentException("Tổng số lượng đặt hàng vượt quá giới hạn cho phép");
            }
        }
        return quantities;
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

    private String resolveOwner(Long customerId, String guestSessionId, String normalizedKey) {
        if (customerId != null) {
            return "customer:" + customerId;
        }
        if (guestSessionId != null && !guestSessionId.isBlank()) {
            return "guest:" + guestSessionId.trim();
        }
        return "legacy:" + normalizedKey;
    }

    private boolean isVnpay(String paymentMethod) {
        return paymentMethod != null && paymentMethod.toLowerCase().contains("vnpay");
    }

    private boolean isCod(String paymentMethod) {
        return paymentMethod != null && paymentMethod.toUpperCase().contains("COD");
    }
}
