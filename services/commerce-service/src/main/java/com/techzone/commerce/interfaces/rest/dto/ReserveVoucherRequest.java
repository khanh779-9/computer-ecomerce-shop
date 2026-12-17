package com.techzone.commerce.interfaces.rest.dto;

public record ReserveVoucherRequest(
        String code,
        Long orderAmount,
        Long orderId,
        Long customerId
) {
}
