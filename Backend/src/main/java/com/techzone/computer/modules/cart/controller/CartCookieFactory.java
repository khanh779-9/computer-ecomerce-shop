package com.techzone.computer.modules.cart.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.regex.Pattern;

/** Issues the opaque, HttpOnly identifier used for an anonymous cart. */
@Component
public class CartCookieFactory {

    public static final String COOKIE_NAME = "TZ_CART_SESSION";
    private static final Duration MAX_AGE = Duration.ofDays(30);
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9_-]{32,100}");

    private final SecureRandom secureRandom = new SecureRandom();
    private final boolean secureCookie;

    public CartCookieFactory(
            @Value("${techzone.cart.guest-cookie-secure:false}") boolean secureCookie) {
        this.secureCookie = secureCookie;
    }

    public String newGuestId() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String sanitize(String value) {
        if (value == null || !VALID_ID.matcher(value).matches()) {
            return null;
        }
        return value;
    }

    public ResponseCookie issue(String guestId) {
        return ResponseCookie.from(COOKIE_NAME, guestId)
                .httpOnly(true)
                .secure(secureCookie)
                .path("/")
                .sameSite("Lax")
                .maxAge(MAX_AGE)
                .build();
    }

    public ResponseCookie expire() {
        return ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secureCookie)
                .path("/")
                .sameSite("Lax")
                .maxAge(0)
                .build();
    }
}
