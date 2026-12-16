package com.techzone.computer.modules.outbox;

import com.techzone.computer.modules.outbox.entity.OutboxDeliveryScope;
import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import com.techzone.computer.modules.outbox.entity.OutboxEventStatus;
import com.techzone.computer.modules.outbox.repository.OutboxEventRepository;
import com.techzone.computer.modules.outbox.service.OutboxEventClaimService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxEventClaimServiceTest {

    @Mock
    private OutboxEventRepository repository;

    @Test
    void claimBatchMarksRowsProcessingAndReturnsFencingTokens() {
        OutboxEvent event = new OutboxEvent();
        event.setId(7L);
        event.setStatus(OutboxEventStatus.PENDING);
        when(repository.lockNextPending(
                any(Instant.class),
                eq(50),
                eq(OutboxDeliveryScope.INTERNAL.name())))
                .thenReturn(List.of(event));

        OutboxEventClaimService service = new OutboxEventClaimService(repository);
        var claims = service.claimBatch();

        assertEquals(1, claims.size());
        assertEquals(7L, claims.get(0).id());
        assertNotNull(claims.get(0).claimToken());
        assertEquals(OutboxEventStatus.PROCESSING, event.getStatus());
        assertNotNull(event.getLockedAt());
        assertEquals(claims.get(0).claimToken(), event.getLockedBy());
        verify(repository).releaseStaleClaims(
                any(Instant.class),
                any(Instant.class),
                eq(OutboxDeliveryScope.INTERNAL.name()));
        verify(repository).saveAll(List.of(event));
    }
}
