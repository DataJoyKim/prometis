package com.prometis.appbuilder.ai.setting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AiSettingRepository extends JpaRepository<AiSetting, Long> {
    Optional<AiSetting> findByApplicationId(String applicationId);
}
