package com.prometis.appbuilder.mcp.token;

import lombok.Getter;

/**
 * MCP 토큰/설정 처리 중 사용자에게 그대로 보여줄 오류. status 는 HTTP 상태 코드다.
 */
@Getter
public class McpException extends RuntimeException {
    private final int status;

    public McpException(int status, String message) {
        super(message);
        this.status = status;
    }

    public static McpException badRequest(String message) {
        return new McpException(400, message);
    }

    public static McpException unauthorized(String message) {
        return new McpException(401, message);
    }

    public static McpException forbidden(String message) {
        return new McpException(403, message);
    }

    public static McpException notFound(String message) {
        return new McpException(404, message);
    }
}
