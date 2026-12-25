package com.prometis.appbuilder.mcp;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 platform.mcp 설정 (AI 개발 지원 MCP 서버, /mcp).
 *
 * @param maxRequestBytes  요청 본문 최대 크기(바이트). 넘으면 413
 * @param callsPerMinute   토큰 하나가 1분에 부를 수 있는 최대 횟수. 넘으면 429
 * @param tokenDefaultDays 토큰 유효 기간 기본값(일)
 * @param tokenMaxDays     토큰 유효 기간 최대값(일). 무기한 토큰은 없다
 * @param maxTables        get_table_schema 가 한 번에 돌려주는 테이블 수 최대값
 * @param maxFiles         validate_dsl / preview_changes 에 한 번에 보낼 수 있는 파일 수 최대값
 * @param simulationTimeoutSeconds simulate_workflow 한 번의 전체 시간 제한(초). 스크립트 하나의 시간 제한(platform.script.timeout)은 따로 적용된다
 * @param previewTtlMinutes preview_view 주소의 유효 시간(분). 주소는 한 번만 열 수 있다
 * @param maxPreviews      한 번에 살아 있을 수 있는 미리보기 수 (애플리케이션 하나는 그 1/10 까지)
 * @param publicBaseUrl    미리보기 주소 앞에 붙일 외부 주소(예: https://app.example.com). 비우면 MCP 요청이 들어온 주소
 */
@ConfigurationProperties(prefix = "platform.mcp")
public record McpProperties(Integer maxRequestBytes, Integer callsPerMinute, Integer tokenDefaultDays, Integer tokenMaxDays,
                            Integer maxTables, Integer maxFiles, Integer simulationTimeoutSeconds,
                            Integer previewTtlMinutes, Integer maxPreviews, String publicBaseUrl) {
    public McpProperties {
        if(maxRequestBytes == null || maxRequestBytes <= 0) maxRequestBytes = 2 * 1024 * 1024;
        if(callsPerMinute == null || callsPerMinute <= 0) callsPerMinute = 60;
        if(tokenDefaultDays == null || tokenDefaultDays <= 0) tokenDefaultDays = 90;
        if(tokenMaxDays == null || tokenMaxDays <= 0) tokenMaxDays = 365;
        if(tokenDefaultDays > tokenMaxDays) tokenDefaultDays = tokenMaxDays;
        if(maxTables == null || maxTables <= 0) maxTables = 500;
        if(maxFiles == null || maxFiles <= 0) maxFiles = 500;
        if(simulationTimeoutSeconds == null || simulationTimeoutSeconds <= 0) simulationTimeoutSeconds = 20;
        if(previewTtlMinutes == null || previewTtlMinutes <= 0) previewTtlMinutes = 10;
        if(maxPreviews == null || maxPreviews <= 0) maxPreviews = 1000;
        if(publicBaseUrl != null && publicBaseUrl.isBlank()) publicBaseUrl = null;
    }
}
