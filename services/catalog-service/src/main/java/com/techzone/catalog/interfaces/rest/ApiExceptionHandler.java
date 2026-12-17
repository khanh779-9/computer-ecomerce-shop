package com.techzone.catalog.interfaces.rest;

import com.techzone.catalog.domain.exception.CatalogConflictException;
import com.techzone.catalog.domain.exception.ImageStorageException;
import com.techzone.catalog.domain.exception.ProductNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ProductNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
            ProductNotFoundException error,
            HttpServletRequest request
    ) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", error.getMessage(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleBadRequest(
            IllegalArgumentException error,
            HttpServletRequest request
    ) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", error.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException error,
            HttpServletRequest request
    ) {
        String message = error.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fieldError -> fieldError.getDefaultMessage() != null
                        ? fieldError.getDefaultMessage()
                        : fieldError.getField() + " không hợp lệ")
                .orElse("Dữ liệu không hợp lệ");
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message, request);
    }

    @ExceptionHandler({
            MissingServletRequestPartException.class,
            MaxUploadSizeExceededException.class
    })
    public ResponseEntity<ApiErrorResponse> handleUploadError(
            Exception error,
            HttpServletRequest request
    ) {
        String message = error instanceof MaxUploadSizeExceededException
                ? "Ảnh sản phẩm không được vượt quá 10 MB"
                : "Vui lòng chọn một ảnh sản phẩm";
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message, request);
    }

    @ExceptionHandler({
            CatalogConflictException.class,
            IllegalStateException.class,
            DataIntegrityViolationException.class
    })
    public ResponseEntity<ApiErrorResponse> handleConflict(
            RuntimeException error,
            HttpServletRequest request
    ) {
        String message = error instanceof DataIntegrityViolationException
                ? "Dữ liệu bị trùng hoặc vi phạm ràng buộc"
                : error.getMessage();
        return error(HttpStatus.CONFLICT, "CONFLICT", message, request);
    }

    @ExceptionHandler(ImageStorageException.class)
    public ResponseEntity<ApiErrorResponse> handleStorage(
            ImageStorageException error,
            HttpServletRequest request
    ) {
        return error(HttpStatus.BAD_GATEWAY, "STORAGE_ERROR", error.getMessage(), request);
    }

    private ResponseEntity<ApiErrorResponse> error(
            HttpStatus status,
            String code,
            String message,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(
                status.value(),
                code,
                message,
                (String) request.getAttribute("X-Correlation-ID")
        ));
    }

    public record ApiErrorResponse(
            int status,
            String error,
            String message,
            String correlationId
    ) {
    }
}
