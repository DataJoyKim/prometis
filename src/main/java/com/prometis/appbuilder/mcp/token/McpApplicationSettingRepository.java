package com.prometis.appbuilder.mcp.token;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface McpApplicationSettingRepository extends JpaRepository<McpApplicationSetting, Long> {
    Optional<McpApplicationSetting> findByApplicationId(String applicationId);

    List<McpApplicationSetting> findByEnabledTrue();
}
