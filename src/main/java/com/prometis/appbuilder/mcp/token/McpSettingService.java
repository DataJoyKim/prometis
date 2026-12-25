package com.prometis.appbuilder.mcp.token;

import com.prometis.appbuilder.platform.application.Application;
import com.prometis.appbuilder.platform.application.ApplicationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 애플리케이션별 AI 연결 설정. 베타 허용(enabled)은 플랫폼 관리자, 스키마 조회 허용(schemaEnabled)은 애플리케이션 관리자가 바꾼다.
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

    /**
     * 플랫폼 콘솔: 애플리케이션마다 베타 허용 여부.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> applications() {
        Set<String> enabled = new HashSet<>();
        settingRepository.findByEnabledTrue().forEach(setting -> enabled.add(setting.getApplicationId()));

        List<Map<String, Object>> rows = new ArrayList<>();
        for(Application application : applicationRepository.findAll()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("applicationId", application.getApplicationId());
            row.put("name", application.getName());
            row.put("status", application.getStatus());
            row.put("enabled", enabled.contains(application.getApplicationId()));
            rows.add(row);
        }
        rows.sort(Comparator.comparing(row -> String.valueOf(row.get("applicationId"))));
        return rows;
    }

    private McpApplicationSetting load(String applicationId) {
        return settingRepository.findByApplicationId(applicationId).orElseGet(() -> McpApplicationSetting.defaults(applicationId));
    }
}
