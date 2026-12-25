package com.prometis.appbuilder.mcp.token;

import java.util.Set;

/**
 * 인증된 MCP 요청. 모든 도구는 applicationId 하나만 다룬다 (도구 인자로 애플리케이션을 받지 않는다).
 */
public record McpPrincipal(Long tokenId, String applicationId, Long userId, Set<McpScope> scopes) {
    public boolean has(McpScope scope) {
        return scopes.contains(scope);
    }
}
