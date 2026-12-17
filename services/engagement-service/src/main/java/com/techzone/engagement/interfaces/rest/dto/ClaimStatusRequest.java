package com.techzone.engagement.interfaces.rest.dto;

import jakarta.validation.constraints.NotBlank;

public record ClaimStatusRequest(
        @NotBlank(message = "Trạng thái không được để trống") String status
) {
}
