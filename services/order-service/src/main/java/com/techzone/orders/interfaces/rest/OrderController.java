package com.techzone.orders.interfaces.rest;

import com.techzone.orders.application.CreateOrderCommand;
import com.techzone.orders.application.OrderService;
import com.techzone.orders.domain.exception.OrderNotFoundException;
import com.techzone.orders.domain.model.Order;
import com.techzone.orders.domain.model.OrderStatus;
import com.techzone.orders.domain.port.OrderAccessTokenIssuer;
import com.techzone.orders.interfaces.rest.dto.CreateOrderRequest;
import com.techzone.orders.interfaces.rest.dto.OrderPageResponse;
import com.techzone.orders.interfaces.rest.dto.OrderResponse;
import com.techzone.orders.interfaces.rest.dto.UpdateOrderStatusRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping({"/api/orders/v1/orders", "/api/orders"})
public class OrderController {

    private final OrderService orderService;
    private final OrderAccessTokenIssuer accessTokenService;
    private final CartCookieFactory cartCookieFactory;

    public OrderController(
            OrderService orderService,
            OrderAccessTokenIssuer accessTokenService,
            CartCookieFactory cartCookieFactory) {
        this.orderService = orderService;
        this.accessTokenService = accessTokenService;
        this.cartCookieFactory = cartCookieFactory;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @Valid @RequestBody CreateOrderRequest req,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie,
            @AuthenticationPrincipal Jwt jwt) {
        Long customerId = userIdFrom(jwt);
        String validGuestCookie = cartCookieFactory.sanitize(guestCookie);
        boolean issueGuestCookie = customerId == null && validGuestCookie == null;
        String guestSessionId = issueGuestCookie
                ? cartCookieFactory.newGuestId()
                : validGuestCookie;

        CreateOrderCommand command = new CreateOrderCommand(
                req.recipientName(), req.phone(), req.address(), req.note(), req.voucherCode(),
                req.paymentMethod(),
                req.items().stream()
                        .map(item -> new CreateOrderCommand.OrderItemCommand(
                                item.productId(), item.quantity()))
                        .toList());
        Order order = orderService.createOrder(command, customerId, idempotencyKey, guestSessionId);
        String accessToken = customerId == null
                ? accessTokenService.issueForOrder(order.id(), order.createdAt())
                : null;

        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.CREATED);
        if (issueGuestCookie) {
            response.header(HttpHeaders.SET_COOKIE,
                    cartCookieFactory.issue(guestSessionId).toString());
        }
        return response.body(OrderResponse.from(order, accessToken));
    }

    @GetMapping
    public OrderPageResponse getAllOrders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return OrderPageResponse.from(orderService.getAllOrders(page, size));
    }

    @GetMapping("/my-orders")
    public OrderPageResponse getMyOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Long customerId = requireCustomerId(jwt);
        return OrderPageResponse.from(orderService.getMyOrders(customerId, page, size));
    }

    @GetMapping("/{id}")
    public OrderResponse getOrderById(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Order-Access-Token", required = false) String accessTokenHeader,
            @RequestParam(required = false) String accessTokenQuery) {
        if (isAdmin(jwt)) {
            return OrderResponse.from(orderService.getOrderById(id), null);
        }
        Long customerId = userIdFrom(jwt);
        if (customerId != null) {
            Order order = orderService.getOrderById(id);
            if (!customerId.equals(order.customerId())) {
                throw new OrderNotFoundException("Không tìm thấy đơn hàng ID: " + id);
            }
            return OrderResponse.from(order, null);
        }
        String accessToken = accessTokenHeader != null && !accessTokenHeader.isBlank()
                ? accessTokenHeader
                : accessTokenQuery;
        if (accessTokenService.verify(accessToken, id)) {
            return OrderResponse.from(orderService.getOrderById(id), null);
        }
        throw new OrderNotFoundException("Không tìm thấy đơn hàng ID: " + id);
    }

    @PatchMapping("/{id}/status")
    public OrderResponse updateOrderStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOrderStatusRequest body) {
        OrderStatus status;
        try {
            status = OrderStatus.valueOf(body.status().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ: " + body.status());
        }
        return OrderResponse.from(orderService.updateOrderStatus(id, status), null);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOrder(@PathVariable Long id) {
        orderService.deleteOrder(id);
    }

    private Long userIdFrom(Jwt jwt) {
        if (jwt == null || !"external".equals(jwt.getClaimAsString("scope"))) {
            return null;
        }
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long requireCustomerId(Jwt jwt) {
        Long userId = userIdFrom(jwt);
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Vui lòng đăng nhập để xem đơn hàng của bạn");
        }
        return userId;
    }

    private boolean isAdmin(Jwt jwt) {
        return jwt != null && "ADMIN".equals(jwt.getClaimAsString("role"))
                && "internal".equals(jwt.getClaimAsString("scope"));
    }
}
