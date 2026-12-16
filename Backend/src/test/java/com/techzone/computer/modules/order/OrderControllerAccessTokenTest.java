package com.techzone.computer.modules.order;

import com.techzone.computer.common.security.OrderAccessTokenService;
import com.techzone.computer.modules.cart.controller.CartCookieFactory;
import com.techzone.computer.modules.order.dto.CreateOrderRequest;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.controller.OrderController;
import com.techzone.computer.modules.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderControllerAccessTokenTest {

    @Mock
    private OrderService orderService;
    @Mock
    private OrderAccessTokenService accessTokenService;
    @Mock
    private CartCookieFactory cartCookieFactory;

    private OrderController controller;

    @BeforeEach
    void setUp() {
        controller = new OrderController(orderService, accessTokenService, cartCookieFactory);
    }

    @Test
    void prefersHeaderTokenOverLegacyQueryToken() {
        OrderResponse expected = mock(OrderResponse.class);
        when(accessTokenService.verify("header-token", 42L)).thenReturn(true);
        when(orderService.getOrderById(42L)).thenReturn(expected);

        OrderResponse actual = controller.getOrderById(
                42L,
                null,
                "header-token",
                "query-token"
        );

        assertSame(expected, actual);
        verify(accessTokenService, never()).verify("query-token", 42L);
    }

    @Test
    void guestCheckoutUsesCartSessionAsIdempotencyOwnerAndIssuesStableToken() {
        CreateOrderRequest request = new CreateOrderRequest(
                "Nguyen Van A",
                "0900000000",
                "Address",
                null,
                null,
                "VNPay",
                List.of());
        OrderResponse order = new OrderResponse(
                42L,
                "PENDING",
                "VNPay",
                "Nguyen Van A",
                "0900000000",
                "Address",
                null,
                null,
                0L,
                100L,
                0L,
                100L,
                Instant.parse("2026-01-01T00:00:00Z"),
                List.of());
        when(cartCookieFactory.sanitize("guest-cookie")).thenReturn("guest-session");
        when(orderService.createOrder(request, null, "checkout-key", "guest-session"))
                .thenReturn(order);
        when(accessTokenService.issueForOrder(42L, order.createdAt()))
                .thenReturn("stable-token");

        var response = controller.createOrder(request, "checkout-key", "guest-cookie", null);

        assertEquals(201, response.getStatusCode().value());
        assertEquals("stable-token", response.getBody().accessToken());
        verify(orderService).createOrder(request, null, "checkout-key", "guest-session");
        verify(accessTokenService).issueForOrder(42L, order.createdAt());
    }
}
