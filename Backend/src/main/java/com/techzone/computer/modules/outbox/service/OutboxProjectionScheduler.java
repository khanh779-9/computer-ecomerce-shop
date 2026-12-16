package com.techzone.computer.modules.outbox.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "techzone.messaging.outbox",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class OutboxProjectionScheduler {

    private final OutboxEventClaimService claimService;
    private final OutboxEventProcessor eventProcessor;
    private final MeterRegistry meterRegistry;

    @Scheduled(fixedDelayString = "${techzone.messaging.outbox.fixed-delay-ms:2000}")
    public void projectPendingEvents() {
        List<OutboxEventClaimService.ClaimedEvent> claims = claimService.claimBatch();
        meterRegistry.counter("techzone.outbox.events.claimed").increment(claims.size());
        for (OutboxEventClaimService.ClaimedEvent claim : claims) {
            try {
                if (eventProcessor.process(claim.id(), claim.claimToken())) {
                    meterRegistry.counter("techzone.outbox.events.published").increment();
                }
            } catch (Exception e) {
                try {
                    eventProcessor.markFailed(claim.id(), claim.claimToken(), e);
                } catch (Exception markError) {
                    log.error("Unable to persist outbox failure state for event {}", claim.id(), markError);
                }
                meterRegistry.counter("techzone.outbox.events.failed").increment();
                log.error("Outbox projection failed for event {}", claim.id(), e);
            }
        }
    }
}
