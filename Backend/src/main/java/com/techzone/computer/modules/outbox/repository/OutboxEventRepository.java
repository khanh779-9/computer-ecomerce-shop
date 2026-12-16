package com.techzone.computer.modules.outbox.repository;

import com.techzone.computer.modules.outbox.entity.OutboxEvent;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    Optional<OutboxEvent> findByEventKey(String eventKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM OutboxEvent e WHERE e.id = :id")
    Optional<OutboxEvent> findByIdForUpdate(@Param("id") Long id);

    @Modifying
    @Query(value = """
            UPDATE outbox_events
               SET status = 'PENDING',
                   available_at = :now,
                   locked_at = NULL,
                   locked_by = NULL
             WHERE status = 'PROCESSING'
               AND delivery_scope = :deliveryScope
               AND locked_at < :cutoff
            """, nativeQuery = true)
    int releaseStaleClaims(
            @Param("cutoff") Instant cutoff,
            @Param("now") Instant now,
            @Param("deliveryScope") String deliveryScope
    );

    @Query(value = """
            SELECT *
              FROM outbox_events
             WHERE status = 'PENDING'
               AND delivery_scope = :deliveryScope
               AND available_at <= :now
             ORDER BY id
             LIMIT :batchSize
               FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockNextPending(
            @Param("now") Instant now,
            @Param("batchSize") int batchSize,
            @Param("deliveryScope") String deliveryScope
    );

    @Modifying
    @Query(value = """
            INSERT INTO outbox_events (
                event_key, aggregate_type, aggregate_id, event_type,
                delivery_scope, event_version, routing_key, payload_hash, payload,
                status, attempts, available_at, created_at, correlation_id
            ) VALUES (
                :eventKey, :aggregateType, :aggregateId, :eventType,
                :deliveryScope, :eventVersion, :routingKey, :payloadHash,
                CAST(:payload AS jsonb), 'PENDING', 0, :availableAt, :createdAt,
                :correlationId
            )
            ON CONFLICT (event_key) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("eventKey") String eventKey,
            @Param("aggregateType") String aggregateType,
            @Param("aggregateId") String aggregateId,
            @Param("eventType") String eventType,
            @Param("deliveryScope") String deliveryScope,
            @Param("eventVersion") Integer eventVersion,
            @Param("routingKey") String routingKey,
            @Param("payloadHash") String payloadHash,
            @Param("payload") String payload,
            @Param("availableAt") Instant availableAt,
            @Param("createdAt") Instant createdAt,
            @Param("correlationId") String correlationId
    );
}
