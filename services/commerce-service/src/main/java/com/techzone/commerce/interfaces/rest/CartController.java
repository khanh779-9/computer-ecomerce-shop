package com.techzone.commerce.interfaces.rest;

import com.techzone.commerce.application.CartService;
import com.techzone.commerce.interfaces.rest.dto.CartItemRequest;
import com.techzone.commerce.interfaces.rest.dto.CartResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/commerce/v1/cart", "/api/cart"})
public class CartController {

    private final CartService cartService;
    private final CartCookieFactory cookieFactory;

    public CartController(CartService cartService, CartCookieFactory cookieFactory) {
        this.cartService = cartService;
        this.cookieFactory = cookieFactory;
    }

    @GetMapping
    public ResponseEntity<CartResponse> getCart(
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartResponse cart = CartResponse.from(cartService.getCart(context.customerId(), context.guestId()));
        return response(cart, context);
    }

    @PostMapping("/items")
    public ResponseEntity<CartResponse> addItem(
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie,
            @Valid @RequestBody CartItemRequest request) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartResponse cart = CartResponse.from(cartService.addItem(
                context.customerId(), context.guestId(), request.productId(), request.quantity()));
        return response(cart, context);
    }

    @PutMapping("/items/{productId}")
    public ResponseEntity<CartResponse> updateQuantity(
            @PathVariable Long productId,
            @RequestParam Integer quantity,
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartResponse cart = CartResponse.from(cartService.updateItemQuantity(
                context.customerId(), context.guestId(), productId, quantity));
        return response(cart, context);
    }

    @DeleteMapping("/items/{productId}")
    public ResponseEntity<CartResponse> removeItem(
            @PathVariable Long productId,
            @AuthenticationPrincipal Jwt jwt,
            @CookieValue(name = CartCookieFactory.COOKIE_NAME, required = false) String guestCookie) {
        CartContext context = resolveContext(jwt, guestCookie);
        CartResponse cart = CartResponse.from(cartService.removeItem(
                context.customerId(), context.guestId(), productId));
        return response(cart, context);
    }

    @DeleteMapping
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
        Long customerId = externalCustomerId(jwt);
        String validGuestCookie = cookieFactory.sanitize(guestCookie);

        if (customerId != null) {
            return new CartContext(customerId, validGuestCookie, false, validGuestCookie != null);
        }
        String guestId = validGuestCookie != null ? validGuestCookie : cookieFactory.newGuestId();
        return new CartContext(null, guestId, validGuestCookie == null, false);
    }

    private Long externalCustomerId(Jwt jwt) {
        if (jwt == null || !"external".equals(jwt.getClaimAsString("scope"))) {
            return null;
        }
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private ResponseEntity<CartResponse> response(CartResponse cart, CartContext context) {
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
