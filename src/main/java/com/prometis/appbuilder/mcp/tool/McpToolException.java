package com.prometis.appbuilder.mcp.tool;

/**
 * 도구 실행 결과로 돌려줄 오류 (MCP 결과의 isError=true). Claude 가 읽고 고칠 수 있는 문장으로 쓴다.
 */
public class McpToolException extends RuntimeException {
    public McpToolException(String message) {
        super(message);
    }
}
