package com.techzone.identity.application;

import com.techzone.identity.domain.model.SystemSetting;
import com.techzone.identity.domain.repository.SystemSettingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SettingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T03:00:00Z");

    @Mock
    private SystemSettingRepository repository;

    private SettingService service;

    @BeforeEach
    void setUp() {
        service = new SettingService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void getByKeyRejectsUnknownSetting() {
        when(repository.findByKey("missing")).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.getByKey("missing"));
    }

    @Test
    void upsertNormalizesKeyAndGuessesValueType() {
        when(repository.findByKey("site.maintenance")).thenReturn(Optional.empty());
        when(repository.upsert(any())).thenAnswer(inv -> inv.getArgument(0));

        SystemSetting result = service.upsert(1L, " Site.Maintenance ", "true", "Bảo trì", null);

        assertEquals("site.maintenance", result.key());
        assertEquals("BOOLEAN", result.valueType());
        assertEquals(1L, result.updatedBy());
        assertEquals(NOW, result.createdAt());
        verify(repository).upsert(any());
    }

    @Test
    void upsertPreservesExistingDescriptionWhenOmitted() {
        SystemSetting existing = new SystemSetting(7L, "site.name", "TechZone", "STRING",
                "Tên site", true, 1L, NOW.minusSeconds(60), NOW.minusSeconds(60));
        when(repository.findByKey("site.name")).thenReturn(Optional.of(existing));
        when(repository.upsert(any())).thenAnswer(inv -> inv.getArgument(0));

        SystemSetting result = service.upsert(2L, "site.name", "TechZone VN", null, null);

        assertEquals("Tên site", result.description());
        assertEquals(true, result.isPublic());
        assertEquals(NOW.minusSeconds(60), result.createdAt());
        assertEquals(NOW, result.updatedAt());
    }

    @Test
    void upsertRejectsBlankValue() {
        assertThrows(IllegalArgumentException.class,
                () -> service.upsert(1L, "site.name", " ", null, null));
    }
}
