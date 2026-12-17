package com.techzone.engagement.domain.repository;

import com.techzone.engagement.domain.model.Notification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository {
    List<Notification> findForCustomer(Long customerId, boolean unreadOnly);
    List<Notification> findRecent(int limit);
    Optional<Notification> findById(Long id);
    boolean markRead(Long id, Long customerId, Instant now);
    int markAllRead(Long customerId, Instant now);
}
