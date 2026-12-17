package com.techzone.commerce.domain.model;

public record VoucherValidation(
        boolean valid,
        String code,
        String description,
        Long discountAmount,
        Boolean isFreeShip,
        String message
) {
    public static VoucherValidation invalid(String message) {
        return new VoucherValidation(false, null, null, null, null, message);
    }
}
