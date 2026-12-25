package com.prometis.appbuilder.mcp.tool;

/**
 * 도구 결과. text 는 사람이/모델이 읽는 본문(마크다운 또는 JSON 문자열), structured 는 JSON 으로 쓸 수 있는 값(없으면 null).
 */
public record McpToolResult(String text, Object structured) {
    public static McpToolResult text(String text) {
        return new McpToolResult(text, null);
    }

    public static McpToolResult json(String text, Object structured) {
        return new McpToolResult(text, structured);
    }
}
