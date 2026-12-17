package com.techzone.engagement.domain.model;

public record CustomerSnapshot(
        Long id,
        String fullName,
        String email,
        String phone,
        String avatar,
        int points
) {
    public CustomerSnapshot(Long id, String fullName, String email, String phone) {
        this(id, fullName, email, phone, null, 0);
    }
}
