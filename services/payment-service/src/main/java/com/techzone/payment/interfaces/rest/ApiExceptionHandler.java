package com.techzone.payment.interfaces.rest;

import com.techzone.payment.domain.exception.PaymentEventProcessingException;
import com.techzone.payment.domain.exception.PaymentIdempotencyConflictException;
import com.techzone.payment.domain.exception.PaymentProviderConfigurationException;
import com.techzone.payment.domain.exception.PaymentSessionExpiredException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.NoSuchElementException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
            NoSuchElementException error,
            HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", error.getMessage(), request);
    }

    @ExceptionHandler(PaymentIdempotencyConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleIdempotencyConflict(
            PaymentIdempotencyConflictException error,
            HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", error.getMessage(), request);
    }

    @ExceptionHandler(PaymentSessionExpiredException.class)
    public ResponseEntity<ApiErrorResponse> handleSessionExpired(
            PaymentSessionExpiredException error,
            HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "PAYMENT_SESSION_EXPIRED", error.getMessage(), request);
    }

    @ExceptionHandler(PaymentEventProcessingException.class)
    public ResponseEntity<ApiErrorResponse> handlePaymentEventFailure(
            PaymentEventProcessingException error,
            HttpServletRequest request) {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "PAYMENT_EVENT_FAILED",
                "Không thể xử lý sự kiện thanh toán, vui lòng thử lại", request);
    }

    @ExceptionHandler(PaymentProviderConfigurationException.class)
    public ResponseEntity<ApiErrorResponse> handleProviderConfiguration(
            PaymentProviderConfigurationException error,
            HttpServletRequest request) {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "PAYMENT_PROVIDER_CONFIGURATION",
                "Cấu hình nhà cung cấp thanh toán chưa sẵn sàng", request);
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<ApiErrorResponse> handleBadRequest(
            RuntimeException error,
            HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", error.getMessage(), request);
    }

    private ResponseEntity<ApiErrorResponse> error(
            HttpStatus status, String code, String message, HttpServletRequest request) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(
                status.value(), code, message, (String) request.getAttribute("X-Correlation-ID")));
    }

    public record ApiErrorResponse(int status, String error, String message, String correlationId) {
    }
}
