package com.techzone.computer.modules.outbox.dto;

import java.time.Instant;

public record OutboxRecoveryResponse(
        Long eventId,
        String eventKey,
        String status,
        int attempts,
        Instant availableAt
) {
}
