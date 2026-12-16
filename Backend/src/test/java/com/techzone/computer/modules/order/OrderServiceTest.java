package com.techzone.computer.modules.order;

import com.techzone.computer.common.exception.IdempotencyConflictException;
import com.techzone.computer.modules.order.dto.CreateOrderRequest;
import com.techzone.computer.modules.order.dto.OrderItemRequest;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.PaymentCaptureCommand;
import com.techzone.computer.modules.order.dto.PaymentCaptureResult;
import com.techzone.computer.modules.order.entity.Order;
import com.techzone.computer.modules.order.entity.OrderItem;
import com.techzone.computer.modules.order.entity.OrderStatus;
import com.techzone.computer.modules.order.repository.OrderRepository;
import com.techzone.computer.modules.order.service.OrderServiceImpl;
import com.techzone.computer.modules.order.util.OrderRequestHasher;
import com.techzone.computer.modules.payment.entity.PaymentTransaction;
import com.techzone.computer.modules.payment.entity.PaymentTransactionStatus;
import com.techzone.computer.modules.payment.repository.PaymentTransactionRepository;
import com.techzone.computer.modules.product.dto.ProductResponse;
import com.techzone.computer.modules.product.service.ProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductService productService;

    @Mock
    private com.techzone.computer.modules.voucher.service.VoucherService voucherService;

    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;

    @InjectMocks
    private OrderServiceImpl orderService;

    @Test
    void createOrderSuccess_callsProductServiceAndCalculatesTotal() {
        ProductResponse product = product(13490000L);
        when(productService.deductStock(1L, 2)).thenReturn(product);
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(1001L);
            return order;
        });

        OrderResponse response = orderService.createOrder(request("COD", null, 2), null, "checkout-key-1001");

        assertNotNull(response);
        assertEquals(1001L, response.id());
        assertEquals("PENDING", response.status());
        assertEquals(26980000L, response.subtotal());
        assertEquals(0L, response.shippingFee());
        assertEquals(26980000L, response.total());
        assertNull(response.voucherCode());

        verify(productService).deductStock(1L, 2);
        verify(orderRepository, atLeastOnce()).save(any(Order.class));
    }

    @Test
    void createOrder_throwsExceptionWhenStockShortage() {
        when(productService.deductStock(1L, 10))
                .thenThrow(new IllegalStateException("Sản phẩm không đủ số lượng tồn kho"));

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> orderService.createOrder(request("COD", null, 10), null, "checkout-key-1002")
        );
        assertTrue(ex.getMessage().contains("không đủ số lượng tồn kho"));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void createOrder_appliesVoucherDiscount() {
        when(productService.deductStock(1L, 1)).thenReturn(product(300000L));
        when(voucherService.reserve("TECHZONE50", 300000L, 1002L, null)).thenReturn(
                com.techzone.computer.modules.voucher.dto.VoucherValidationResult.builder()
                        .valid(true)
                        .code("TECHZONE50")
                        .discountAmount(50000L)
                        .isFreeShip(false)
                        .build()
        );
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(1002L);
            return order;
        });

        OrderResponse response = orderService.createOrder(
                request("COD", "TECHZONE50"), null, "checkout-key-1003");

        assertEquals(300000L, response.subtotal());
        assertEquals(50000L, response.discountAmount());
        assertEquals(280000L, response.total());
        assertEquals("TECHZONE50", response.voucherCode());
    }

    @Test
    void createOrder_rejectsInvalidVoucherAndRollsBackInTransaction() {
        when(productService.deductStock(1L, 1)).thenReturn(product(300000L));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(1004L);
            return order;
        });
        when(voucherService.reserve("FAKE", 300000L, 1004L, null))
                .thenThrow(new IllegalArgumentException("Mã giảm giá không tồn tại hoặc đã hết hạn"));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> orderService.createOrder(request("COD", "FAKE"), null, "checkout-key-1004")
        );
        assertTrue(ex.getMessage().contains("tồn tại"));
        verify(orderRepository).save(any(Order.class));
    }

    @Test
    void createOrder_replaysSameIdempotentRequestWithoutDeductingStockAgain() {
        CreateOrderRequest request = request("COD", null);
        Order existing = new Order();
        existing.setId(1005L);
        existing.setUserId(null);
        existing.setStatus(OrderStatus.PENDING);
        existing.setPaymentMethod("COD");
        existing.setRecipientName(request.recipientName());
        existing.setPhone(request.phone());
        existing.setAddress(request.address());
        existing.setSubtotal(300000L);
        existing.setDiscountAmount(0L);
        existing.setShippingFee(30000L);
        existing.setTotal(330000L);
        existing.setIdempotencyKey("checkout-key-1005");
        existing.setIdempotencyOwner("legacy:checkout-key-1005");
        existing.setRequestHash(OrderRequestHasher.hash(request));

        when(orderRepository.findByIdempotencyOwnerAndIdempotencyKey(
                "legacy:checkout-key-1005", "checkout-key-1005"))
                .thenReturn(Optional.of(existing));

        OrderResponse response = orderService.createOrder(request, null, "checkout-key-1005");

        assertEquals(1005L, response.id());
        verifyNoInteractions(productService);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void createOrder_rejectsIdempotencyKeyReusedWithDifferentPayload() {
        CreateOrderRequest request = request("COD", null);
        Order existing = new Order();
        existing.setId(1006L);
        existing.setRequestHash("0".repeat(64));
        when(orderRepository.findByIdempotencyOwnerAndIdempotencyKey(
                "legacy:checkout-key-1006", "checkout-key-1006"))
                .thenReturn(Optional.of(existing));

        assertThrows(
                IdempotencyConflictException.class,
                () -> orderService.createOrder(request, null, "checkout-key-1006")
        );
        verifyNoInteractions(productService);
    }

    @Test
    void guestIdempotencyIsScopedToOpaqueCartSession() {
        when(productService.deductStock(1L, 1)).thenReturn(product(300000L));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(1010L);
            return order;
        });

        orderService.createOrder(request("COD", null), null, "same-checkout-key-123", "guest-session-a");
        orderService.createOrder(request("COD", null), null, "same-checkout-key-123", "guest-session-b");

        verify(orderRepository).findByIdempotencyOwnerAndIdempotencyKey(
                "guest:guest-session-a", "same-checkout-key-123");
        verify(orderRepository).findByIdempotencyOwnerAndIdempotencyKey(
                "guest:guest-session-b", "same-checkout-key-123");
        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository, atLeastOnce()).save(orderCaptor.capture());
        assertTrue(orderCaptor.getAllValues().stream()
                .allMatch(order -> order.getIdempotencyOwner().startsWith("guest:")));
    }

    @Test
    void createOrderRejectsLineTotalOverflow() {
        when(productService.deductStock(1L, 2)).thenReturn(product(1L, Long.MAX_VALUE));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> orderService.createOrder(request("COD", null, 2), null, "checkout-overflow")
        );

        assertTrue(error.getMessage().contains("vượt quá giới hạn"));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void createOrderLocksProductsInAscendingIdOrder() {
        CreateOrderRequest request = new CreateOrderRequest(
                "Trần Văn Minh",
                "0912345678",
                "123 Nguyễn Huệ, TP.HCM",
                "Giao sớm",
                null,
                "COD",
                List.of(
                        new OrderItemRequest(3L, 1),
                        new OrderItemRequest(1L, 1),
                        new OrderItemRequest(2L, 1)
                )
        );
        when(productService.deductStock(anyLong(), anyInt()))
                .thenAnswer(invocation -> product(invocation.getArgument(0), 300000L));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(1020L);
            return order;
        });

        orderService.createOrder(request, null, "checkout-lock-order");

        org.mockito.InOrder inOrder = inOrder(productService);
        inOrder.verify(productService).deductStock(1L, 1);
        inOrder.verify(productService).deductStock(2L, 1);
        inOrder.verify(productService).deductStock(3L, 1);
    }

    @Test
    void createOrderRejectsAggregatedQuantityOverflow() {
        CreateOrderRequest request = new CreateOrderRequest(
                "Trần Văn Minh",
                "0912345678",
                "123 Nguyễn Huệ, TP.HCM",
                "Giao sớm",
                null,
                "COD",
                List.of(
                        new OrderItemRequest(1L, Integer.MAX_VALUE),
                        new OrderItemRequest(1L, Integer.MAX_VALUE)
                )
        );

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> orderService.createOrder(request, null, "checkout-quantity-overflow")
        );

        assertTrue(error.getMessage().contains("Tổng số lượng"));
        verifyNoInteractions(productService);
    }

    @Test
    void updateOrderStatus_rejectsUnknownStatus() {
        Order order = order(1003L, OrderStatus.PENDING);
        when(orderRepository.findByIdForUpdate(1003L)).thenReturn(Optional.of(order));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> orderService.updateOrderStatus(1003L, "NOT_A_STATUS")
        );

        assertTrue(ex.getMessage().contains("Trạng thái không hợp lệ"));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void updateOrderStatus_rejectsIllegalTransition() {
        Order order = order(1007L, OrderStatus.PENDING);
        when(orderRepository.findByIdForUpdate(1007L)).thenReturn(Optional.of(order));

        assertThrows(
                IllegalStateException.class,
                () -> orderService.updateOrderStatus(1007L, "SHIPPING")
        );
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancelUnpaidOrder_restoresStockAndReleasesVoucherExactlyOnce() {
        Order order = order(1008L, OrderStatus.PENDING);
        OrderItem item = new OrderItem();
        item.setProductId(1L);
        item.setProductName("Laptop");
        item.setUnitPrice(150000L);
        item.setQuantity(2);
        order.addItem(item);
        when(orderRepository.findByIdForUpdate(1008L)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findAllByOrderIdAndStatusIn(anyLong(), anyList()))
                .thenReturn(List.of());
        when(orderRepository.save(order)).thenReturn(order);

        orderService.cancelUnpaidOrder(1008L, "payment-failed");
        orderService.cancelUnpaidOrder(1008L, "payment-failed");

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertNotNull(order.getStockRestoredAt());
        verify(productService, times(1)).restoreStock(1L, 2);
        verify(voucherService, times(1)).release(1008L);
    }

    @Test
    void cancellationDoesNotRollbackWhenLegacyProductNoLongerExists() {
        Order order = order(1011L, OrderStatus.PENDING);
        OrderItem item = new OrderItem();
        item.setProductId(null);
        item.setProductName("Deleted laptop");
        item.setUnitPrice(150000L);
        item.setQuantity(2);
        order.addItem(item);
        when(orderRepository.findByIdForUpdate(1011L)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findAllByOrderIdAndStatusIn(anyLong(), anyList()))
                .thenReturn(List.of());
        when(orderRepository.save(order)).thenReturn(order);

        orderService.cancelUnpaidOrder(1011L, "payment-timeout");

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals("MISSING_PRODUCT", item.getStockCompensationStatus());
        verify(voucherService).release(1011L);
        verifyNoInteractions(productService);
    }

    @Test
    void successfulCaptureIsAppliedToOrderAtomically() {
        Order order = order(1012L, OrderStatus.PENDING);
        order.setPaymentDeadlineAt(Instant.now().plusSeconds(600));
        when(orderRepository.findByIdForUpdate(1012L)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);

        PaymentCaptureResult result = orderService.applyPaymentCapture(
                1012L,
                new PaymentCaptureCommand(77L, Instant.now(), false));

        assertEquals(PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED, result.disposition());
        assertEquals(OrderStatus.PAID, order.getStatus());
        assertEquals(77L, order.getCapturedPaymentTransactionId());
        verify(voucherService).markUsed(1012L);
    }

    @Test
    void lateCaptureRequiresRefundAndDoesNotMarkOrderPaid() {
        Order order = order(1013L, OrderStatus.PENDING);
        order.setPaymentDeadlineAt(Instant.now().minusSeconds(1));
        when(orderRepository.findByIdForUpdate(1013L)).thenReturn(Optional.of(order));
        when(orderRepository.save(order)).thenReturn(order);

        PaymentCaptureResult result = orderService.applyPaymentCapture(
                1013L,
                new PaymentCaptureCommand(78L, Instant.now(), false));

        assertEquals(PaymentCaptureResult.PaymentCaptureDisposition.REFUND_REQUIRED, result.disposition());
        assertEquals(OrderStatus.REFUND_REQUIRED, order.getStatus());
        verify(voucherService, never()).markUsed(anyLong());
    }

    @Test
    void secondCaptureIsClassifiedAsDuplicateCapture() {
        Order order = order(1014L, OrderStatus.PAID);
        order.setCapturedPaymentTransactionId(70L);
        when(orderRepository.findByIdForUpdate(1014L)).thenReturn(Optional.of(order));

        PaymentCaptureResult result = orderService.applyPaymentCapture(
                1014L,
                new PaymentCaptureCommand(71L, Instant.now(), false));

        assertEquals(PaymentCaptureResult.PaymentCaptureDisposition.DUPLICATE_CAPTURE, result.disposition());
        assertEquals(OrderStatus.PAID, order.getStatus());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void replayingAcceptedCaptureAfterDeadlineRemainsPaid() {
        Order order = order(1016L, OrderStatus.PAID);
        order.setCapturedPaymentTransactionId(70L);
        order.setPaymentDeadlineAt(Instant.now().minusSeconds(1));
        when(orderRepository.findByIdForUpdate(1016L)).thenReturn(Optional.of(order));

        PaymentCaptureResult result = orderService.applyPaymentCapture(
                1016L,
                new PaymentCaptureCommand(70L, null, false));

        assertEquals(PaymentCaptureResult.PaymentCaptureDisposition.ACCEPTED, result.disposition());
        assertEquals(OrderStatus.PAID, order.getStatus());
        verify(voucherService, never()).markUsed(anyLong());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancellationReconcilesAnAlreadyCapturedPayment() {
        Order order = order(1015L, OrderStatus.PENDING);
        PaymentTransaction transaction = new PaymentTransaction();
        transaction.setId(80L);
        transaction.setOrderId(1015L);
        transaction.setStatus(PaymentTransactionStatus.SUCCEEDED);
        when(orderRepository.findByIdForUpdate(1015L)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findAllByOrderIdAndStatusIn(
                eq(1015L), anyList())).thenReturn(List.of(transaction));
        when(orderRepository.save(order)).thenReturn(order);

        var result = orderService.cancelUnpaidOrderWithResult(1015L, "payment-timeout");

        assertFalse(result.cancelledNow());
        assertEquals(OrderStatus.PAID, order.getStatus());
        assertEquals(80L, order.getCapturedPaymentTransactionId());
        verify(voucherService).markUsed(1015L);
        verify(productService, never()).restoreStock(anyLong(), anyInt());
    }

    @Test
    void getOrderById_rejectsUnauthorizedViewer() {
        Order order = order(1004L, OrderStatus.PENDING);
        order.setUserId(42L);
        when(orderRepository.findByIdAndDeletedAtIsNull(1004L)).thenReturn(Optional.of(order));

        assertThrows(
                NoSuchElementException.class,
                () -> orderService.getOrderById(1004L, 99L, false, null)
        );
    }

    @Test
    void getOrderById_allowsOwner() {
        Order order = order(1009L, OrderStatus.PENDING);
        order.setUserId(42L);
        when(orderRepository.findByIdAndDeletedAtIsNull(1009L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.getOrderById(1009L, 42L, false, null);

        assertEquals(1009L, response.id());
        assertEquals("PENDING", response.status());
    }

    private CreateOrderRequest request(String paymentMethod, String voucherCode) {
        return request(paymentMethod, voucherCode, 1);
    }

    private CreateOrderRequest request(String paymentMethod, String voucherCode, int quantity) {
        return new CreateOrderRequest(
                "Trần Văn Minh",
                "0912345678",
                "123 Nguyễn Huệ, TP.HCM",
                "Giao sớm",
                voucherCode,
                paymentMethod,
                List.of(new OrderItemRequest(1L, quantity))
        );
    }

    private ProductResponse product(long price) {
        return product(1L, price);
    }

    private ProductResponse product(long id, long price) {
        return new ProductResponse(
                id, "MT-LT-001", "Laptop Asus Vivobook 15", "Asus", "Laptop",
                price, price, 4.7, 86, 214, 4, "laptop", "#c7d2fe"
        );
    }

    private Order order(Long id, OrderStatus status) {
        Order order = new Order();
        order.setId(id);
        order.setStatus(status);
        order.setPaymentMethod("COD");
        order.setRecipientName("Trần Văn Minh");
        order.setPhone("0912345678");
        order.setAddress("123 Nguyễn Huệ, TP.HCM");
        order.setSubtotal(300000L);
        order.setDiscountAmount(0L);
        order.setShippingFee(30000L);
        order.setTotal(330000L);
        return order;
    }
}
