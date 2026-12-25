package com.prometis.appbuilder.mcp.log;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * MCP 호출 로그. JSON-RPC 요청 하나(initialize, tools/list, tools/call ...)에 한 줄이고, 인증에 실패한 요청도 남긴다.
 * 도구 인자와 결과 본문은 남기지 않는다 (DSL·스키마가 들어 있다). 무엇을 불렀는지와 결과만 남긴다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(indexes = {
        @Index(name = "MCP_CALL_LOG_IX1", columnList = "applicationId,calledDate")
})
@Entity
public class McpCallLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    // 인증 전에 막힌 요청은 비어 있다
    @Column(length = 100)
    private String applicationId;
    @Column
    private Long tokenId;
    @Column
    private Long userId;
    @Column(length = 100)
    private String method;
    @Column(length = 100)
    private String toolName;
    // SUCCESS / TOOL_ERROR / PROTOCOL_ERROR / DENIED
    @Column(nullable = false, length = 20)
    private String result;
    @Column(length = 500)
    private String message;
    @Column(length = 64)
    private String clientIp;
    @Column
    private Long durationMs;
    @Column(nullable = false)
    private LocalDateTime calledAt;
    @Column(nullable = false)
    private LocalDate calledDate;
}
