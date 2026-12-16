package com.techzone.computer.modules.cart.controller;

import com.techzone.computer.common.security.JwtSubjects;
import com.techzone.computer.modules.cart.dto.CartDto;
import com.techzone.computer.modules.cart.dto.CartItemRequest;
import com.techzone.computer.modules.cart.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
@Tag(name = "Shopping Cart", description = "Endpoints cho giỏ hàng người dùng và khách vãng lai")
public class CartController {

    private final CartService cartService;
    private final CartCookieFactory cookieFactory;

    @GetMapping
    @Operation(summary = "Lấy giỏ hàng của khách hàng đăng nhập hoặc khách vãng lai")
    public ResponseEntity<CartDto> getCart(
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartDto cart = cartService.getCart(context.customerId(), context.guestId());
        return response(cart, context);
    }

    @PostMapping("/items")
    @Operation(summary = "Thêm sản phẩm vào giỏ hàng")
    public ResponseEntity<CartDto> addItem(
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie,
            @Valid @RequestBody CartItemRequest request) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartDto cart = cartService.addItem(
                context.customerId(), context.guestId(), request.getProductId(), request.getQuantity());
        return response(cart, context);
    }

    @PutMapping("/items/{productId}")
    @Operation(summary = "Cập nhật số lượng sản phẩm trong giỏ")
    public ResponseEntity<CartDto> updateQuantity(
            @PathVariable Long productId,
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie,
            @RequestParam Integer quantity) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartDto cart = cartService.updateItemQuantity(
                context.customerId(), context.guestId(), productId, quantity);
        return response(cart, context);
    }

    @DeleteMapping("/items/{productId}")
    @Operation(summary = "Xóa sản phẩm khỏi giỏ hàng")
    public ResponseEntity<CartDto> removeItem(
            @PathVariable Long productId,
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartDto cart = cartService.removeItem(context.customerId(), context.guestId(), productId);
        return response(cart, context);
    }

    @DeleteMapping
    @Operation(summary = "Xóa sạch toàn bộ giỏ hàng")
    public ResponseEntity<Void> clearCart(
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie) {
        CartContext context = resolveContext(jwt, guestCookie);
        cartService.clearCart(context.customerId(), context.guestId());
        if (context.expireCookie()) {
            return ResponseEntity.noContent()
                    .header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString())
                    .build();
        }
        return ResponseEntity.noContent().build();
    }

    private CartContext resolveContext(Jwt jwt, String guestCookie) {
        Long customerId = JwtSubjects.externalCustomerId(jwt);
        String validGuestCookie = cookieFactory.sanitize(guestCookie);

        if (customerId != null) {
            return new CartContext(customerId, validGuestCookie, false, validGuestCookie != null);
        }
        String guestId = validGuestCookie != null ? validGuestCookie : cookieFactory.newGuestId();
        return new CartContext(null, guestId, validGuestCookie == null, false);
    }

    private ResponseEntity<CartDto> response(CartDto cart, CartContext context) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (context.expireCookie()) {
            builder.header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString());
        } else if (context.issueCookie()) {
            builder.header(HttpHeaders.SET_COOKIE, cookieFactory.issue(context.guestId()).toString());
        }
        return builder.body(cart);
    }

    private record CartContext(Long customerId, String guestId, boolean issueCookie, boolean expireCookie) {
    }
}
