package com.techzone.identity.interfaces.rest.dto;

import com.techzone.identity.domain.model.SystemSetting;

public record SettingResponse(
        Long id,
        String key,
        String value,
        String valueType,
        String description,
        Boolean isPublic,
        Long updatedBy,
        String updatedAt
) {
    public static SettingResponse from(SystemSetting s) {
        return new SettingResponse(
                s.id(), s.key(), s.value(), s.valueType(), s.description(),
                s.isPublic(), s.updatedBy(), s.updatedAt() == null ? null : s.updatedAt().toString());
    }
}
