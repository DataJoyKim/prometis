package com.prometis.appbuilder.mcp.token;

import com.prometis.appbuilder.platform.application.Application;
import com.prometis.appbuilder.platform.application.ApplicationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 애플리케이션별 MCP 설정. 사용 여부(enabled, 기본 꺼짐)와 스키마 조회 허용(schemaEnabled)을 애플리케이션 관리자가 바꾼다.
 */
@Service
@RequiredArgsConstructor
public class McpSettingService {
    private final McpApplicationSettingRepository settingRepository;
    private final ApplicationRepository applicationRepository;

    @Transactional(readOnly = true)
    public McpApplicationSetting get(String applicationId) {
        return settingRepository.findByApplicationId(applicationId).orElseGet(() -> McpApplicationSetting.defaults(applicationId));
    }

    @Transactional
    public McpApplicationSetting changeEnabled(String applicationId, boolean enabled) {
        if(applicationRepository.findByApplicationId(applicationId).isEmpty()) {
            throw McpException.notFound("애플리케이션이 없습니다.");
        }
        McpApplicationSetting setting = load(applicationId);
        setting.changeEnabled(enabled);
        return settingRepository.save(setting);
    }

    @Transactional
    public McpApplicationSetting changeSchemaEnabled(String applicationId, boolean schemaEnabled) {
        McpApplicationSetting setting = load(applicationId);
        setting.changeSchemaEnabled(schemaEnabled);
        return settingRepository.save(setting);
    }

    private McpApplicationSetting load(String applicationId) {
        return settingRepository.findByApplicationId(applicationId).orElseGet(() -> McpApplicationSetting.defaults(applicationId));
    }
}
