package com.techzone.computer.modules.order.repository;

import com.techzone.computer.modules.order.entity.Order;
import com.techzone.computer.modules.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Page<Order> findAllByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    Page<Order> findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long userId, Pageable pageable);

    Optional<Order> findByIdAndDeletedAtIsNull(Long id);

    Optional<Order> findByIdempotencyOwnerAndIdempotencyKey(
            String idempotencyOwner,
            String idempotencyKey);

    boolean existsByUserIdAndItems_ProductId(Long userId, Long productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id AND o.deletedAt IS NULL")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    /**
     * Serialize concurrent requests carrying the same idempotency key inside
     * this PostgreSQL transaction. The unique index remains the final guard.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:lockKey, 0))", nativeQuery = true)
    Integer acquireIdempotencyLock(@Param("lockKey") String lockKey);

    List<Order> findByStatusInAndPaymentDeadlineAtLessThanEqualAndDeletedAtIsNull(
            Collection<OrderStatus> statuses,
            Instant deadline,
            Pageable pageable
    );
}
