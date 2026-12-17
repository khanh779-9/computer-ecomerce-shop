package com.techzone.engagement.application;

import com.techzone.engagement.domain.model.Notification;
import com.techzone.engagement.domain.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private NotificationRepository repository;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void listForCustomerDelegatesWithUnreadFlag() {
        when(repository.findForCustomer(11L, true)).thenReturn(List.of(notification(1L, 11L, false)));

        assertEquals(1, service.listForCustomer(11L, true).size());
        verify(repository).findForCustomer(11L, true);
    }

    @Test
    void markReadRejectsNotificationOfAnotherCustomer() {
        when(repository.findById(1L)).thenReturn(Optional.of(notification(1L, 99L, false)));

        assertThrows(NoSuchElementException.class, () -> service.markRead(11L, 1L));
        verify(repository, never()).markRead(1L, 11L, NOW);
    }

    @Test
    void markReadUpdatesUnreadNotification() {
        Notification unread = notification(1L, 11L, false);
        Notification read = notification(1L, 11L, true);
        when(repository.findById(1L)).thenReturn(Optional.of(unread), Optional.of(read));
        when(repository.markRead(1L, 11L, NOW)).thenReturn(true);

        Notification result = service.markRead(11L, 1L);

        verify(repository).markRead(1L, 11L, NOW);
        assertEquals(true, result.read());
        assertEquals(NOW, result.readAt());
    }

    @Test
    void markReadIsIdempotentWhenAlreadyRead() {
        Notification read = notification(1L, 11L, true);
        when(repository.findById(1L)).thenReturn(Optional.of(read));

        service.markRead(11L, 1L);

        verify(repository, never()).markRead(1L, 11L, NOW);
    }

    @Test
    void markAllReadUpdatesOnlyCustomerNotifications() {
        when(repository.markAllRead(11L, NOW)).thenReturn(3);

        assertEquals(3, service.markAllRead(11L));
        verify(repository).markAllRead(11L, NOW);
    }

    private Notification notification(Long id, Long customerId, boolean read) {
        return new Notification(id, "CUSTOMER", customerId, null, "ORDER", "Tiêu đề",
                "Nội dung", null, read, NOW, read ? NOW : null);
    }
}
