package com.techzone.identity.domain.repository;

import com.techzone.identity.domain.model.SystemSetting;

import java.util.List;
import java.util.Optional;

public interface SystemSettingRepository {
    List<SystemSetting> findAllOrdered();
    Optional<SystemSetting> findByKey(String key);
    SystemSetting upsert(SystemSetting setting);
}
