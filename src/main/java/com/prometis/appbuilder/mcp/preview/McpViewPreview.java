package com.prometis.appbuilder.mcp.preview;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * preview_view 가 만든 미리보기 하나. 서버를 여러 대 띄워도 어느 서버에서나 열리도록 DB 에 둔다.
 * 토큰은 SHA-256 으로만 남긴다. 화면은 한 번만 열리고(openedAt), expiresAt 이 지나면 지운다.
 * 초안 내용(definition/source/workflowResponses)은 화면을 그리는 데만 쓴다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(indexes = {
        @Index(name = "MCP_VIEW_PREVIEW_UX1", columnList = "tokenHash", unique = true),
        @Index(name = "MCP_VIEW_PREVIEW_IX1", columnList = "applicationId"),
        @Index(name = "MCP_VIEW_PREVIEW_IX2", columnList = "expiresAt")
})
@Entity
public class McpViewPreview {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 64)
    private String tokenHash;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false, length = 100)
    private String objectCode;
    // VIEW_BUILDER / FILE
    @Column(nullable = false, length = 20)
    private String objectType;
    // VIEW_BUILDER: 런타임 화면이 받는 정의 JSON
    @Lob
    @Column
    private String definition;
    // FILE: page.html
    @Lob
    @Column
    private String source;
    // {workflowCode: {메시지ID: 행 배열}} JSON
    @Lob
    @Column
    private String workflowResponses;
    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    private LocalDateTime expiresAt;
    @Column
    private LocalDateTime openedAt;
}
