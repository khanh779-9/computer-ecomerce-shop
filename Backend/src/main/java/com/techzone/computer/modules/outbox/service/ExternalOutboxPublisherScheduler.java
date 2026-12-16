package com.techzone.computer.modules.outbox.service;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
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
        prefix = "techzone.messaging.catalog-events",
        name = "enabled",
        havingValue = "true"
)
public class ExternalOutboxPublisherScheduler {

    private final OutboxEventClaimService claimService;
    private final ExternalOutboxEventProcessor eventProcessor;
    private final MeterRegistry meterRegistry;

    @Scheduled(fixedDelayString = "${techzone.messaging.catalog-events.fixed-delay-ms:1000}")
    public void publishPendingEvents() {
        List<OutboxEventClaimService.ClaimedEvent> claims =
                claimService.claimBatch(OutboxDeliveryScope.EXTERNAL);
        meterRegistry.counter("techzone.outbox.external.events.claimed")
                .increment(claims.size());

        for (OutboxEventClaimService.ClaimedEvent claim : claims) {
            try {
                if (eventProcessor.process(claim.id(), claim.claimToken())) {
                    meterRegistry.counter("techzone.outbox.external.events.published").increment();
                }
            } catch (Exception e) {
                try {
                    eventProcessor.markFailed(claim.id(), claim.claimToken(), e);
                } catch (Exception markError) {
                    log.error("Unable to persist external outbox failure for event {}",
                            claim.id(), markError);
                }
                meterRegistry.counter("techzone.outbox.external.events.failed").increment();
                log.error("External outbox publish failed for event {}", claim.id(), e);
            }
        }
    }
}
