package com.techzone.orders.application;

import com.techzone.orders.domain.exception.IdempotencyConflictException;
import com.techzone.orders.domain.model.CancellationResult;
import com.techzone.orders.domain.model.InventoryItem;
import com.techzone.orders.domain.model.Order;
import com.techzone.orders.domain.model.OrderItem;
import com.techzone.orders.domain.model.OrderStatus;
import com.techzone.orders.domain.model.VoucherReservation;
import com.techzone.orders.domain.port.TransactionRunner;
import com.techzone.orders.domain.port.VoucherReservationPort;
import com.techzone.orders.domain.repository.InventoryRepository;
import com.techzone.orders.domain.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");
    private static final String KEY = "checkout-key-0001";

    @Mock
    private OrderRepository orders;
    @Mock
    private InventoryRepository inventory;
    @Mock
    private VoucherReservationPort vouchers;

    private OrderService service;

    private final TransactionRunner direct = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new OrderService(orders, inventory, vouchers, direct,
                Clock.fixed(NOW, ZoneOffset.UTC), 15);
        lenient().doAnswer(inv -> {
            Order order = inv.getArgument(0);
            return order.withId(100L, order.items().stream()
                    .map(item -> item.withOrderId(100L).withId(1L)).toList());
        }).when(orders).insert(any());
        lenient().when(orders.findByIdempotencyOwnerAndKey(anyString(), anyString()))
                .thenReturn(Optional.empty());
        lenient().when(inventory.deductStock(anyLong(), anyInt())).thenAnswer(inv -> {
            long pid = inv.getArgument(0);
            int qty = inv.getArgument(1);
            return new InventoryItem(pid, "Laptop " + pid, 100_000L, 10 - qty, true);
        });
    }

    @Test
    void createOrderAppliesVoucherAndFreeShipping() {
        when(vouchers.reserve(eq("SAVE10"), eq(200_000L), eq(100L), eq(11L)))
                .thenReturn(new VoucherReservation("SAVE10", 20_000L, true));

        Order order = service.createOrder(command("SAVE10", "COD"),
                11L, KEY, null);

        assertEquals(OrderStatus.PENDING, order.status());
        assertEquals(200_000L, order.subtotal());
        assertEquals(20_000L, order.discountAmount());
        assertEquals(0L, order.shippingFee());
        assertEquals(180_000L, order.total());
        assertEquals("SAVE10", order.voucherCode());
        verify(orders).update(any());
    }

    @Test
    void createOrderAddsShippingFeeForSmallOrders() {
        Order order = service.createOrder(command(null, "COD", 1), null, KEY, "guest-session");

        assertEquals(100_000L, order.subtotal());
        assertEquals(30_000L, order.shippingFee());
        assertEquals(130_000L, order.total());
        verify(vouchers, never()).reserve(anyString(), anyLong(), any(), any());
    }

    @Test
    void createOrderRejectsReusedKeyWithDifferentPayload() {
        Order existing = new Order(100L, 11L, OrderStatus.PENDING, "COD", "A", "0900000000",
                "addr", null, null, 0L, 100_000L, 30_000L, 130_000L, KEY, "customer:11",
                "different-hash", null, null, null, 0L, null, NOW, NOW, List.of());
        when(orders.findByIdempotencyOwnerAndKey("customer:11", KEY))
                .thenReturn(Optional.of(existing));

        assertThrows(IdempotencyConflictException.class,
                () -> service.createOrder(command(null, "COD"), 11L, KEY, null));
        verify(orders, never()).insert(any());
    }

    @Test
    void createOrderReplaysExistingOrderForSamePayload() {
        CreateOrderCommand command = command(null, "COD");
        Order existing = new Order(100L, 11L, OrderStatus.PENDING, "COD", "Nguyen Van A",
                "0900000000", "123 Le Loi", null, null, 0L, 100_000L, 30_000L, 130_000L,
                KEY, "customer:11", OrderRequestHasher.hash(command), null, null, null,
                0L, null, NOW, NOW, List.of());
        when(orders.findByIdempotencyOwnerAndKey("customer:11", KEY))
                .thenReturn(Optional.of(existing));

        Order order = service.createOrder(command, 11L, KEY, null);

        assertSame(existing, order);
        verify(inventory, never()).deductStock(anyLong(), anyInt());
    }

    @Test
    void createOrderRejectsMissingItems() {
        CreateOrderCommand empty = new CreateOrderCommand("A", "0900000000", "addr", null,
                null, "COD", List.of());
        assertThrows(IllegalArgumentException.class,
                () -> service.createOrder(empty, 11L, KEY, null));
    }

    @Test
    void cancelUnpaidOrderRestoresStockAndReleasesVoucher() {
        OrderItem item = new OrderItem(1L, 100L, 7L, "Laptop 7", 100_000L, 2, null, null, null);
        Order pending = new Order(100L, 11L, OrderStatus.PENDING, "VNPAY", "A", "0900000000",
                "addr", null, "SAVE10", 10_000L, 200_000L, 0L, 190_000L, KEY, "customer:11",
                "hash", null, NOW.plusSeconds(900), null, 0L, null, NOW, NOW, List.of(item));
        when(orders.findByIdForUpdate(100L)).thenReturn(Optional.of(pending));

        CancellationResult result = service.cancelUnpaidOrder(100L, "payment-timeout");

        assertTrue(result.cancelledNow());
        assertEquals(OrderStatus.CANCELLED, result.order().status());
        verify(inventory).restoreStock(7L, 2);
        verify(vouchers).release(100L);
        verify(orders).update(any());
    }

    @Test
    void cancelUnpaidOrderDoesNotCancelPaidOrder() {
        Order paid = new Order(100L, 11L, OrderStatus.PAID, "VNPAY", "A", "0900000000",
                "addr", null, null, 0L, 100_000L, 30_000L, 130_000L, KEY, "customer:11",
                "hash", null, null, null, 0L, 900L, NOW, NOW, List.of());
        when(orders.findByIdForUpdate(100L)).thenReturn(Optional.of(paid));

        CancellationResult result = service.cancelUnpaidOrder(100L, "payment-timeout");

        assertFalse(result.cancelledNow());
        verify(inventory, never()).restoreStock(anyLong(), anyInt());
    }

    @Test
    void statusTransitionToPaidMarksVoucherUsed() {
        Order pending = new Order(100L, 11L, OrderStatus.PENDING, "VNPAY", "A", "0900000000",
                "addr", null, "SAVE10", 10_000L, 100_000L, 30_000L, 120_000L, KEY, "customer:11",
                "hash", null, NOW.plusSeconds(900), null, 0L, null, NOW, NOW, List.of());
        when(orders.findByIdForUpdate(100L)).thenReturn(Optional.of(pending));

        Order updated = service.updateOrderStatus(100L, OrderStatus.PAID);

        assertEquals(OrderStatus.PAID, updated.status());
        verify(vouchers).markUsed(100L);
        verify(orders).update(any());
    }

    @Test
    void statusTransitionSkipsInvalidJump() {
        Order pending = new Order(100L, 11L, OrderStatus.PENDING, "COD", "A", "0900000000",
                "addr", null, null, 0L, 100_000L, 30_000L, 130_000L, KEY, "customer:11",
                "hash", null, null, null, 0L, null, NOW, NOW, List.of());
        when(orders.findByIdForUpdate(100L)).thenReturn(Optional.of(pending));

        assertThrows(IllegalStateException.class,
                () -> service.updateOrderStatus(100L, OrderStatus.SHIPPING));
        verify(orders, never()).update(any());
    }

    @Test
    void deleteRequiresCancelledStatus() {
        Order pending = new Order(100L, 11L, OrderStatus.PENDING, "COD", "A", "0900000000",
                "addr", null, null, 0L, 100_000L, 30_000L, 130_000L, KEY, "customer:11",
                "hash", null, null, null, 0L, null, NOW, NOW, List.of());
        when(orders.findByIdForUpdate(100L)).thenReturn(Optional.of(pending));

        assertThrows(IllegalStateException.class, () -> service.deleteOrder(100L));
    }

    private CreateOrderCommand command(String voucherCode, String paymentMethod) {
        return command(voucherCode, paymentMethod, 2);
    }

    private CreateOrderCommand command(String voucherCode, String paymentMethod, int quantity) {
        return new CreateOrderCommand(
                "Nguyen Van A", "0900000000", "123 Le Loi", null, voucherCode, paymentMethod,
                List.of(new CreateOrderCommand.OrderItemCommand(7L, quantity)));
    }
}
