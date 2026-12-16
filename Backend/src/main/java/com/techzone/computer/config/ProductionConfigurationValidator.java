package com.techzone.computer.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Fails fast in production when deployment secrets, trusted-proxy settings,
 * cookie hardening, or browser origins are unsafe.
 */
@Component
@Profile("prod")
public class ProductionConfigurationValidator {

    private static final Pattern ISSUER_PATTERN = Pattern.compile("[A-Za-z0-9._:-]{3,128}");
    private static final Set<String> KNOWN_DATABASE_PASSWORDS = Set.of(
            "123", "postgres", "password", "change-me", "changeme", "secret"
    );

    private final String jwtSecret;
    private final String jwtIssuer;
    private final String databasePassword;
    private final String vnpayTmnCode;
    private final String vnpayHashSecret;
    private final String vnpayReturnUrl;
    private final String allowedOrigins;
    private final boolean secureGuestCookie;
    private final String trustedProxyRegex;

    public ProductionConfigurationValidator(
            @Value("${JWT_SECRET:}") String jwtSecret,
            @Value("${JWT_ISSUER:techzone-computer}") String jwtIssuer,
            @Value("${DB_PASSWORD:${DATABASE_PASSWORD:}}") String databasePassword,
            @Value("${VNPAY_TMN_CODE:}") String vnpayTmnCode,
            @Value("${VNPAY_HASH_SECRET:}") String vnpayHashSecret,
            @Value("${vnpay.return-url:}") String vnpayReturnUrl,
            @Value("${CORS_ALLOWED_ORIGINS:}") String allowedOrigins,
            @Value("${techzone.cart.guest-cookie-secure:false}") boolean secureGuestCookie,
            @Value("${TRUSTED_PROXY_REGEX:}") String trustedProxyRegex
    ) {
        this.jwtSecret = jwtSecret;
        this.jwtIssuer = jwtIssuer;
        this.databasePassword = databasePassword;
        this.vnpayTmnCode = vnpayTmnCode;
        this.vnpayHashSecret = vnpayHashSecret;
        this.vnpayReturnUrl = vnpayReturnUrl;
        this.allowedOrigins = allowedOrigins;
        this.secureGuestCookie = secureGuestCookie;
        this.trustedProxyRegex = trustedProxyRegex;
    }

    @PostConstruct
    void validate() {
        if (jwtSecret == null
                || jwtSecret.length() < 32
                || isPlaceholder(jwtSecret)) {
            throw new IllegalStateException(
                    "JWT_SECRET phải là khóa ngẫu nhiên riêng, dài tối thiểu 32 ký tự");
        }
        if (jwtIssuer == null
                || !ISSUER_PATTERN.matcher(jwtIssuer.trim()).matches()) {
            throw new IllegalStateException("JWT_ISSUER không hợp lệ");
        }
        if (databasePassword == null
                || databasePassword.isBlank()
                || KNOWN_DATABASE_PASSWORDS.contains(databasePassword.toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "DB_PASSWORD trong production không được dùng giá trị mặc định hoặc yếu");
        }
        if (vnpayTmnCode == null
                || vnpayTmnCode.isBlank()
                || isPlaceholder(vnpayTmnCode)) {
            throw new IllegalStateException("VNPAY_TMN_CODE chưa được cấu hình");
        }
        if (vnpayHashSecret == null
                || vnpayHashSecret.length() < 16
                || isPlaceholder(vnpayHashSecret)) {
            throw new IllegalStateException(
                    "VNPAY_HASH_SECRET phải là secret thật của merchant, dài tối thiểu 16 ký tự");
        }
        if (vnpayReturnUrl == null
                || !vnpayReturnUrl.startsWith("https://")
                || vnpayReturnUrl.contains("localhost")) {
            throw new IllegalStateException(
                    "VNPAY_RETURN_URL trong production phải là URL HTTPS không dùng localhost");
        }
        validateAllowedOrigins();
        if (!secureGuestCookie) {
            throw new IllegalStateException(
                    "techzone.cart.guest-cookie-secure phải là true trong production");
        }
        if (trustedProxyRegex == null || trustedProxyRegex.isBlank()) {
            throw new IllegalStateException(
                    "TRUSTED_PROXY_REGEX phải được cấu hình rõ; dùng ^$ nếu không có reverse proxy");
        }
    }

    private void validateAllowedOrigins() {
        if (allowedOrigins == null || allowedOrigins.isBlank() || allowedOrigins.contains("*")) {
            throw new IllegalStateException(
                    "CORS_ALLOWED_ORIGINS phải liệt kê rõ các origin HTTPS được phép");
        }

        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        if (origins.isEmpty()) {
            throw new IllegalStateException(
                    "CORS_ALLOWED_ORIGINS phải liệt kê rõ các origin HTTPS được phép");
        }
        boolean invalid = origins.stream().anyMatch(origin ->
                !origin.startsWith("https://")
                        || origin.contains("localhost")
                        || origin.contains("127.0.0.1")
                        || origin.contains(" "));
        if (invalid) {
            throw new IllegalStateException(
                    "CORS_ALLOWED_ORIGINS trong production chỉ được chứa origin HTTPS không dùng localhost");
        }
    }

    private boolean isPlaceholder(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return normalized.contains("change-me")
                || normalized.contains("dev-secret")
                || normalized.contains("replace-with")
                || normalized.contains("your-sandbox")
                || normalized.contains("local-compose-only")
                || normalized.contains("ci-only")
                || normalized.contains("placeholder")
                || normalized.contains("example-secret");
    }
}
