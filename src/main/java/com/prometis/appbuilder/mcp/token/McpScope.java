package com.prometis.appbuilder.mcp.token;

import java.util.*;

/**
 * MCP 토큰으로 부를 수 있는 도구의 범위.
 * READ     : 지식(가이드/명세/예시)과 이 애플리케이션의 맥락(메타데이터, 데이터소스, 테이블 스키마) 조회
 * VALIDATE : DSL 검증과 변경 목록 계산. 아무것도 저장하지 않는다
 * 어떤 범위도 메타데이터 DB, 업무 DB, 외부 시스템에 쓰지 않는다.
 */
public enum McpScope {
    READ, VALIDATE;

    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<McpScope> of(String code) {
        if(code == null) {
            return Optional.empty();
        }
        String value = code.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(scope -> scope.name().equals(value)).findFirst();
    }

    // 저장 형식: "read,validate" (정해진 순서)
    public static String join(Collection<McpScope> scopes) {
        return new TreeSet<>(scopes).stream().map(McpScope::code).reduce((a, b) -> a + "," + b).orElse("");
    }

    public static Set<McpScope> parse(String joined) {
        Set<McpScope> scopes = EnumSet.noneOf(McpScope.class);
        if(joined != null) {
            for(String code : joined.split(",")) {
                of(code).ifPresent(scopes::add);
            }
        }
        return scopes;
    }
}
