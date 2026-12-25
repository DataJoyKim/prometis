package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;

import java.util.Map;

/**
 * MCP 도구 하나. 모든 도구는 읽기 전용이다 (메타데이터 DB, 업무 DB, 외부 시스템에 쓰지 않는다).
 * 다루는 애플리케이션은 principal.applicationId() 하나뿐이고, 인자로 애플리케이션을 받지 않는다.
 */
public interface McpTool {
    String name();

    String title();

    String description();

    // JSON Schema (type: object)
    Map<String, Object> inputSchema();

    McpScope scope();

    /**
     * @return 도구 결과. 사용자가 고칠 수 있는 잘못(없는 ID, 잘못된 인자)은 McpToolException 으로 알린다
     */
    McpToolResult call(McpPrincipal principal, JsonNode arguments);
}
