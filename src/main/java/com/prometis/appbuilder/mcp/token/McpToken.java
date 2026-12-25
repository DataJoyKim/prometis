package com.prometis.appbuilder.mcp.token;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * AI 개발 지원 MCP 토큰. 애플리케이션 하나에 묶이고, 발급한 애플리케이션 관리자의 이름으로 쓰인다.
 * 원문은 발급할 때 한 번만 보여주고 SHA-256 해시만 저장한다. 폐기하면 행을 지운다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "mcp_token",
        uniqueConstraints = {@UniqueConstraint(name = "MCP_TOKEN_UQ", columnNames = {"tokenHash"})},
        indexes = {@Index(name = "MCP_TOKEN_IX1", columnList = "applicationId")})
@Entity
public class McpToken {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false, length = 100)
    private String name;
    // SHA-256 hex
    @Column(nullable = false, length = 64)
    private String tokenHash;
    // 화면에서 어느 토큰인지 알아보도록 원문 앞부분만 둔다 (예: pmcp_ab12)
    @Column(nullable = false, length = 20)
    private String tokenPrefix;
    // "read,validate"
    @Column(nullable = false, length = 100)
    private String scopes;
    @Column(nullable = false)
    private Long issuerUserId;
    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    private LocalDateTime expiresAt;
    @Column
    private LocalDateTime lastUsedAt;

    public Set<McpScope> scopeSet() {
        return McpScope.parse(scopes);
    }

    public boolean isExpired(LocalDateTime now) {
        return !now.isBefore(expiresAt);
    }
}
