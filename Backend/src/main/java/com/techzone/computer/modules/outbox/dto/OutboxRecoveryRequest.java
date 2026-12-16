package com.techzone.computer.modules.outbox.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OutboxRecoveryRequest(
        @NotBlank(message = "Lý do requeue là bắt buộc")
        @Size(max = 500, message = "Lý do requeue không được vượt quá 500 ký tự")
        String reason
) {
}
