package com.techzone.identity.interfaces.rest.dto;

import com.techzone.identity.domain.model.Address;

import java.time.Instant;

public record AddressResponse(
        Long id,
        String label,
        String recipientName,
        String phone,
        String addressLine,
        String province,
        String district,
        String ward,
        Boolean isDefault,
        Instant createdAt,
        Instant updatedAt
) {
    public static AddressResponse from(Address a) {
        return new AddressResponse(
                a.id(), a.label(), a.recipientName(), a.phone(), a.addressLine(),
                a.province(), a.district(), a.ward(), a.isDefault(), a.createdAt(), a.updatedAt());
    }
}
