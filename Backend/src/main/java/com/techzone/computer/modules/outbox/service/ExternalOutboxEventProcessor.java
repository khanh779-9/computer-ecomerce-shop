package com.techzone.computer.modules.outbox.service;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Publishes EXTERNAL outbox rows and persists broker delivery state. */
@Service
@RequiredArgsConstructor
public class ExternalOutboxEventProcessor {

    private static final int MAX_ATTEMPTS = 10;

    private final OutboxEventRepository outboxEventRepository;
    private final ExternalEventPublisher externalEventPublisher;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean process(Long eventId, String claimToken) {
        OutboxEvent event = outboxEventRepository.findByIdForUpdate(eventId).orElse(null);
        if (!ownsClaim(event, claimToken)) {
            return false;
        }
        if (event.getDeliveryScope() != OutboxDeliveryScope.EXTERNAL) {
            throw new IllegalStateException(
                    "Outbox event không thuộc EXTERNAL delivery scope: " + eventId);
        }

        externalEventPublisher.publish(event);

        event.setStatus(OutboxEventStatus.PUBLISHED);
        event.setPublishedAt(Instant.now());
        event.setLastError(null);
        event.setLockedAt(null);
        event.setLockedBy(null);
        outboxEventRepository.save(event);
        return true;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markFailed(Long eventId, String claimToken, Exception error) {
        OutboxEvent event = outboxEventRepository.findByIdForUpdate(eventId).orElse(null);
        if (!ownsClaim(event, claimToken)) {
            return false;
        }
        if (event.getDeliveryScope() != OutboxDeliveryScope.EXTERNAL) {
            return false;
        }

        int attempts = event.getAttempts() == null ? 1 : event.getAttempts() + 1;
        event.setAttempts(attempts);
        event.setLastError(truncate(error.getMessage()));
        event.setLockedAt(null);
        event.setLockedBy(null);

        if (attempts >= MAX_ATTEMPTS) {
            event.setStatus(OutboxEventStatus.FAILED);
        } else {
            long delaySeconds = Math.min(300L, 1L << Math.min(attempts, 8));
            event.setStatus(OutboxEventStatus.PENDING);
            event.setAvailableAt(Instant.now().plus(delaySeconds, ChronoUnit.SECONDS));
        }
        outboxEventRepository.save(event);
        return true;
    }

    private boolean ownsClaim(OutboxEvent event, String claimToken) {
        return event != null
                && event.getStatus() == OutboxEventStatus.PROCESSING
                && claimToken != null
                && Objects.equals(event.getLockedBy(), claimToken);
    }

    private String truncate(String message) {
        if (message == null) {
            return "Unknown error";
        }
        return message.length() > 2000 ? message.substring(0, 2000) : message;
    }
}
