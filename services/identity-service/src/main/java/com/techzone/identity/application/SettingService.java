package com.techzone.identity.application;

import com.techzone.identity.domain.model.SystemSetting;
import com.techzone.identity.domain.repository.SystemSettingRepository;

import java.time.Clock;
import java.util.List;
import java.util.NoSuchElementException;

/** System setting use cases. */
public final class SettingService {

    private final SystemSettingRepository repository;
    private final Clock clock;

    public SettingService(SystemSettingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public List<SystemSetting> listAll() {
        return repository.findAllOrdered();
    }

    public SystemSetting getByKey(String key) {
        return repository.findByKey(key)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy cấu hình: " + key));
    }

    public SystemSetting upsert(Long updatedBy, String key, String value, String description, Boolean isPublic) {
        String normalizedKey = key == null ? "" : key.trim().toLowerCase();
        if (normalizedKey.isEmpty()) {
            throw new IllegalArgumentException("Khóa cấu hình không hợp lệ");
        }
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Giá trị cấu hình không được để trống");
        }
        SystemSetting existing = repository.findByKey(normalizedKey).orElse(null);
        java.time.Instant now = clock.instant();
        SystemSetting setting = new SystemSetting(
                existing == null ? null : existing.id(),
                normalizedKey,
                value,
                existing == null ? guessValueType(value) : existing.valueType(),
                description != null && !description.isBlank()
                        ? description : (existing == null ? null : existing.description()),
                isPublic != null ? isPublic : (existing != null && existing.isPublic()),
                updatedBy,
                existing == null ? now : existing.createdAt(),
                now
        );
        return repository.upsert(setting);
    }

    private String guessValueType(String value) {
        if (value == null) {
            return "STRING";
        }
        if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
            return "BOOLEAN";
        }
        try {
            Integer.parseInt(value);
            return "NUMBER";
        } catch (NumberFormatException ignored) {
            return "STRING";
        }
    }
}
