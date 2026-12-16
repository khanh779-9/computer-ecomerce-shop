package com.techzone.computer.modules.outbox.service;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OutboxEventClaimService {

    private final OutboxEventRepository outboxEventRepository;

    @Value("${techzone.messaging.outbox.batch-size:50}")
    private int batchSize = 50;

    @Value("${techzone.messaging.outbox.claim-timeout-seconds:60}")
    private long claimTimeoutSeconds = 60L;

    /**
     * Claims a bounded batch using PostgreSQL row locks. SKIP LOCKED lets
     * multiple application instances dispatch different rows concurrently.
     * Each row receives a unique fencing token so a stale worker cannot
     * overwrite work already reclaimed by another worker.
     */
    @Transactional
    public List<ClaimedEvent> claimBatch() {
        return claimBatch(OutboxDeliveryScope.INTERNAL);
    }

    /**
     * Claims only events belonging to one delivery scope. Internal payment
     * projection and external RabbitMQ publishing therefore cannot steal each
     * other's rows.
     */
    @Transactional
    public List<ClaimedEvent> claimBatch(OutboxDeliveryScope deliveryScope) {
        Instant now = Instant.now();
        outboxEventRepository.releaseStaleClaims(
                now.minusSeconds(claimTimeoutSeconds),
                now,
                deliveryScope.name()
        );

        List<OutboxEvent> events = outboxEventRepository.lockNextPending(
                now,
                batchSize,
                deliveryScope.name()
        );
        for (OutboxEvent event : events) {
            event.setStatus(OutboxEventStatus.PROCESSING);
            event.setLockedAt(now);
            event.setLockedBy(UUID.randomUUID().toString());
        }
        outboxEventRepository.saveAll(events);
        return events.stream()
                .map(event -> new ClaimedEvent(event.getId(), event.getLockedBy()))
                .toList();
    }

    public record ClaimedEvent(Long id, String claimToken) {
    }
}
