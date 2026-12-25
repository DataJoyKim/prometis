package com.prometis.appbuilder.mcp.token;

import jakarta.persistence.*;
import lombok.*;

/**
 * 애플리케이션별 AI 연결(MCP) 설정.
 * enabled       : 베타 허용 여부. 플랫폼 관리자만 바꾼다. 꺼져 있으면 토큰 발급도 MCP 요청도 막힌다. 행이 없으면 꺼짐
 * schemaEnabled : get_table_schema 사용 여부. 애플리케이션 관리자가 바꾼다. 행이 없으면 켜짐
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "mcp_application_setting",
        uniqueConstraints = {@UniqueConstraint(name = "MCP_APPLICATION_SETTING_UQ", columnNames = {"applicationId"})})
@Entity
public class McpApplicationSetting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false)
    private Boolean enabled;
    @Column(nullable = false)
    private Boolean schemaEnabled;

    public static McpApplicationSetting defaults(String applicationId) {
        return McpApplicationSetting.builder().applicationId(applicationId).enabled(false).schemaEnabled(true).build();
    }

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    public boolean isSchemaEnabled() {
        return !Boolean.FALSE.equals(schemaEnabled);
    }

    public void changeEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void changeSchemaEnabled(boolean schemaEnabled) {
        this.schemaEnabled = schemaEnabled;
    }
}
