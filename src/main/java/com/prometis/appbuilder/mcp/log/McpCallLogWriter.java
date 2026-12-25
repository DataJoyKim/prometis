package com.prometis.appbuilder.mcp.log;

import com.prometis.appbuilder.app.log.AccessLogWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class McpCallLogWriter {
    public static final String SUCCESS = "SUCCESS";
    public static final String TOOL_ERROR = "TOOL_ERROR";
    public static final String PROTOCOL_ERROR = "PROTOCOL_ERROR";
    public static final String DENIED = "DENIED";

    private final AccessLogWriter accessLogWriter;
    private final McpCallLogRepository repository;

    public record Entry(String applicationId, Long tokenId, Long userId, String method, String toolName,
                        String result, String message, String clientIp, long durationMs) {
    }

    public void write(Entry entry) {
        LocalDateTime now = LocalDateTime.now();
        accessLogWriter.write("MCP 호출", () -> repository.save(McpCallLog.builder()
                .applicationId(entry.applicationId())
                .tokenId(entry.tokenId())
                .userId(entry.userId())
                .method(AccessLogWriter.truncate(entry.method(), 100))
                .toolName(AccessLogWriter.truncate(entry.toolName(), 100))
                .result(entry.result())
                .message(AccessLogWriter.truncate(entry.message(), 500))
                .clientIp(AccessLogWriter.truncate(entry.clientIp(), 64))
                .durationMs(entry.durationMs())
                .calledAt(now)
                .calledDate(now.toLocalDate())
                .build()));
    }
}
