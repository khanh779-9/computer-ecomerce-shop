package com.techzone.computer.modules.order.controller;

import com.techzone.computer.common.security.OrderAccessTokenService;
import com.techzone.computer.modules.cart.controller.CartCookieFactory;
import com.techzone.computer.modules.order.dto.CreateOrderRequest;
import com.techzone.computer.modules.order.dto.OrderResponse;
import com.techzone.computer.modules.order.dto.UpdateOrderStatusRequest;
import com.techzone.computer.modules.order.service.OrderService;
import jakarta.validation.Valid;
import java.util.NoSuchElementException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final OrderAccessTokenService accessTokenService;
    private final CartCookieFactory cartCookieFactory;

    public OrderController(
            OrderService orderService,
            OrderAccessTokenService accessTokenService,
            CartCookieFactory cartCookieFactory) {
        this.orderService = orderService;
        this.accessTokenService = accessTokenService;
        this.cartCookieFactory = cartCookieFactory;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @Valid @RequestBody CreateOrderRequest req,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @CookieValue(
                    name = CartCookieFactory.COOKIE_NAME,
                    required = false) String guestCookie,
            @AuthenticationPrincipal Jwt jwt) {
        Long customerId = userIdFrom(jwt);
        String validGuestCookie = cartCookieFactory.sanitize(guestCookie);
        boolean issueGuestCookie = customerId == null && validGuestCookie == null;
        String guestSessionId = issueGuestCookie
                ? cartCookieFactory.newGuestId()
                : validGuestCookie;

        OrderResponse order = orderService.createOrder(
                req,
                customerId,
                idempotencyKey,
                guestSessionId);
        if (customerId == null) {
            order = order.withAccessToken(
                    accessTokenService.issueForOrder(order.id(), order.createdAt()));
        }

        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.CREATED);
        if (issueGuestCookie) {
            response.header(HttpHeaders.SET_COOKIE,
                    cartCookieFactory.issue(guestSessionId).toString());
        }
        return response.body(order);
    }

    @GetMapping
    public Page<OrderResponse> getAllOrders(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return orderService.getAllOrders(pageable);
    }

    @GetMapping("/my-orders")
    public Page<OrderResponse> getMyOrders(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Long userId = requireUserId(jwt);
        return orderService.getMyOrders(userId, pageable);
    }

    @GetMapping("/{id}")
    public OrderResponse getOrderById(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Order-Access-Token", required = false) String accessTokenHeader,
            @RequestParam(required = false) String accessTokenQuery
    ) {
        Long customerId = userIdFrom(jwt);
        if (isAdmin(jwt)) {
            return orderService.getOrderById(id);
        }
        if (customerId != null) {
            return orderService.getOrderById(id, customerId, false, null);
        }

        // Prefer the header so bearer-like guest tokens do not leak through
        // request URLs and edge/access logs. Keep the query parameter only as
        // a compatibility fallback for existing clients.
        String accessToken = accessTokenHeader != null && !accessTokenHeader.isBlank()
                ? accessTokenHeader
                : accessTokenQuery;
        if (accessTokenService.verify(accessToken, id)) {
            return orderService.getOrderById(id);
        }
        throw new NoSuchElementException("Không tìm thấy đơn hàng ID: " + id);
    }

    @PatchMapping("/{id}/status")
    public OrderResponse updateOrderStatus(@PathVariable Long id,
                                           @Valid @RequestBody UpdateOrderStatusRequest body) {
        return orderService.updateOrderStatus(id, body.status());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOrder(@PathVariable Long id) {
        orderService.deleteOrder(id);
    }

    private Long userIdFrom(Jwt jwt) {
        // Chỉ tin sub là customer id khi token có scope=external (token nội bộ có ID_space riêng)
        return com.techzone.computer.common.security.JwtSubjects.externalCustomerId(jwt);
    }

    private Long requireUserId(Jwt jwt) {
        Long userId = userIdFrom(jwt);
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để xem đơn hàng của bạn");
        }
        return userId;
    }

    private boolean isAdmin(Jwt jwt) {
        return jwt != null && "ADMIN".equals(jwt.getClaimAsString("role"));
    }
}
