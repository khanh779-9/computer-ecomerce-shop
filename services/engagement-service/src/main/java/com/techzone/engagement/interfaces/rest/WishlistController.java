package com.techzone.engagement.interfaces.rest;

import com.techzone.engagement.application.WishlistService;
import com.techzone.engagement.interfaces.rest.dto.WishlistItemResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping({"/api/engagement/v1/wishlist", "/api/wishlist"})
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    @GetMapping
    public ResponseEntity<List<WishlistItemResponse>> getMyWishlist(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(wishlistService.getMyWishlist(requireCustomerId(jwt)).stream()
                .map(WishlistItemResponse::from).toList());
    }

    @PostMapping("/{productId}")
    @ResponseStatus(HttpStatus.CREATED)
    public WishlistItemResponse add(
            @PathVariable Long productId,
            @AuthenticationPrincipal Jwt jwt) {
        return WishlistItemResponse.from(wishlistService.add(requireCustomerId(jwt), productId));
    }

    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long productId, @AuthenticationPrincipal Jwt jwt) {
        wishlistService.remove(requireCustomerId(jwt), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@AuthenticationPrincipal Jwt jwt) {
        wishlistService.clear(requireCustomerId(jwt));
    }

    private Long requireCustomerId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Vui lòng đăng nhập để sử dụng danh sách yêu thích");
        }
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token không hợp lệ");
        }
    }
}
