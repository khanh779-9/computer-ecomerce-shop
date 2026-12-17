package com.techzone.engagement.application;

import com.techzone.engagement.domain.model.Notification;
import com.techzone.engagement.domain.repository.NotificationRepository;

import java.time.Clock;
import java.util.List;
import java.util.NoSuchElementException;

public class NotificationService {

    private final NotificationRepository repository;
    private final Clock clock;

    public NotificationService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public List<Notification> listForCustomer(Long customerId, boolean unreadOnly) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu định danh khách hàng");
        }
        return repository.findForCustomer(customerId, unreadOnly);
    }

    public Notification markRead(Long customerId, Long notificationId) {
        Notification notification = repository.findById(notificationId)
                .filter(n -> customerId != null && customerId.equals(n.customerId()))
                .orElseThrow(() -> new NoSuchElementException(
                        "Không tìm thấy thông báo ID: " + notificationId));
        if (!notification.read()) {
            repository.markRead(notificationId, customerId, clock.instant());
            return repository.findById(notificationId).orElse(notification);
        }
        return notification;
    }

    public int markAllRead(Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Thiếu định danh khách hàng");
        }
        return repository.markAllRead(customerId, clock.instant());
    }

    public List<Notification> listRecent(int limit) {
        int safeLimit = Math.min(Math.max(1, limit), 200);
        return repository.findRecent(safeLimit);
    }
}
