package com.techzone.computer.modules.outbox.controller;

import com.techzone.computer.modules.outbox.dto.OutboxRecoveryRequest;
import com.techzone.computer.modules.outbox.dto.OutboxRecoveryResponse;
import com.techzone.computer.modules.outbox.service.OutboxRecoveryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/outbox/events")
@RequiredArgsConstructor
public class OutboxOpsController {

    private final OutboxRecoveryService outboxRecoveryService;

    @PostMapping("/{eventId}/requeue")
    public OutboxRecoveryResponse requeue(
            @PathVariable Long eventId,
            @Valid @RequestBody OutboxRecoveryRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        String actor = jwt == null || jwt.getSubject() == null
                ? "admin"
                : jwt.getSubject();
        return outboxRecoveryService.requeueFailed(eventId, actor, request.reason());
    }
}
