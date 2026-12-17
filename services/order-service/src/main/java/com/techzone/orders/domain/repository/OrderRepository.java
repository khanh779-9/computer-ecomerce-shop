package com.techzone.orders.domain.repository;

import com.techzone.orders.domain.model.Order;
import com.techzone.orders.domain.model.PageResult;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderRepository {
    void acquireIdempotencyLock(String lockKey);
    Optional<Order> findByIdempotencyOwnerAndKey(String owner, String key);
    Order insert(Order order);
    void update(Order order);
    Optional<Order> findByIdForUpdate(Long id);
    Optional<Order> findByIdAndDeletedAtIsNull(Long id);
    PageResult<Order> findPage(Long customerId, int page, int size);
    List<Long> findExpiredPaymentCandidates(Instant now, int limit);
    boolean hasPurchased(Long customerId, Long productId, Long orderId);
    boolean orderContainsProduct(Long orderId, Long productId);
}
