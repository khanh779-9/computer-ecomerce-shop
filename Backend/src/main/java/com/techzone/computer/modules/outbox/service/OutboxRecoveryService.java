package com.techzone.computer.modules.outbox.service;

import com.techzone.computer.modules.outbox.dto.OutboxRecoveryResponse;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventRecoveryAudit;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRecoveryAuditRepository;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Controlled recovery for dead-lettered outbox events. Recovery is explicit,
 * role-protected and append-only audited.
 */
@Service
@RequiredArgsConstructor
public class OutboxRecoveryService {

    private static final int MAX_ACTOR_LENGTH = 128;
    private static final int MAX_REASON_LENGTH = 500;

    private final OutboxEventRepository outboxEventRepository;
    private final OutboxEventRecoveryAuditRepository recoveryAuditRepository;

    @Transactional
    public OutboxRecoveryResponse requeueFailed(
            Long eventId,
            String actor,
            String reason) {
        if (eventId == null) {
            throw new IllegalArgumentException("Thiếu outbox event ID");
        }
        String normalizedActor = normalizeActor(actor);
        String normalizedReason = normalizeReason(reason);

        OutboxEvent event = outboxEventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new java.util.NoSuchElementException(
                        "Không tìm thấy outbox event ID: " + eventId));
        if (event.getStatus() != OutboxEventStatus.FAILED) {
            throw new IllegalStateException(
                    "Chỉ có thể requeue outbox event ở trạng thái FAILED");
        }

        event.setStatus(OutboxEventStatus.PENDING);
        event.setAttempts(0);
        event.setAvailableAt(Instant.now());
        event.setLastError(null);
        event.setLockedAt(null);
        event.setLockedBy(null);
        outboxEventRepository.save(event);

        OutboxEventRecoveryAudit audit = new OutboxEventRecoveryAudit();
        audit.setEventId(event.getId());
        audit.setAction("REQUEUE_FAILED");
        audit.setActor(normalizedActor);
        audit.setReason(normalizedReason);
        audit.setCreatedAt(Instant.now());
        recoveryAuditRepository.save(audit);

        return new OutboxRecoveryResponse(
                event.getId(),
                event.getEventKey(),
                event.getStatus().name(),
                event.getAttempts(),
                event.getAvailableAt());
    }

    private String normalizeActor(String actor) {
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("Thiếu actor để requeue outbox event");
        }
        String normalized = actor.trim();
        if (normalized.length() > MAX_ACTOR_LENGTH) {
            throw new IllegalArgumentException("Actor không được vượt quá 128 ký tự");
        }
        return normalized;
    }

    private String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Thiếu lý do để requeue outbox event");
        }
        String normalized = reason.trim();
        if (normalized.length() > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("Lý do không được vượt quá 500 ký tự");
        }
        return normalized;
    }
}
