package com.techzone.orders.interfaces.rest.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateOrderRequest(
        @NotBlank @Size(max = 150) String recipientName,
        @NotBlank @Size(max = 20) String phone,
        @NotBlank @Size(max = 2000) String address,
        @Size(max = 2000) String note,
        @Size(max = 50) String voucherCode,
        @NotBlank @Size(max = 50) String paymentMethod,
        @NotEmpty @Size(max = 100) @Valid List<OrderItemRequest> items
) {
}
