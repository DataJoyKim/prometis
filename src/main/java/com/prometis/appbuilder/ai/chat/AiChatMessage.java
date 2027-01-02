package com.prometis.appbuilder.ai.chat;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 대화 한 줄. AI 의 답은 RUNNING 으로 먼저 만들고, 처리하는 동안 content / steps 를 계속 고쳐 쓴다
 * (화면은 이 행을 주기적으로 읽는다. 새로고침해도, 서버가 여러 대여도 진행 상황이 보인다).
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "ai_chat_message", indexes = {
        @Index(name = "AI_CHAT_MESSAGE_IX1", columnList = "conversationId"),
        @Index(name = "AI_CHAT_MESSAGE_IX2", columnList = "createdDate")
})
@Entity
public class AiChatMessage {
    public static final String ROLE_USER = "USER";
    public static final String ROLE_ASSISTANT = "ASSISTANT";
    /** 초안 적용처럼 대화 사이에 있었던 일 */
    public static final String ROLE_EVENT = "EVENT";

    public static final String RUNNING = "RUNNING";
    public static final String DONE = "DONE";
    public static final String FAILED = "FAILED";
    public static final String CANCELED = "CANCELED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false)
    private Long conversationId;
    @Column(nullable = false, length = 20)
    private String role;
    @Column(nullable = false, length = 20)
    private String status;
    @Lob
    @Column
    private String content;
    // 한 일 목록 (JSON [{name, label, detail, result}])
    @Lob
    @Column
    private String steps;
    // 사용자가 직접 실행할 SQL 스크립트 (JSON [AiSqlScript])
    @Lob
    @Column
    private String scripts;
    @Column(length = 1000)
    private String errorMessage;
    @Column
    private Long inputTokens;
    @Column
    private Long outputTokens;
    // 중지 버튼을 눌렀다. 처리 중인 서버가 읽고 멈춘다
    @Column(nullable = false)
    private Boolean cancelRequested;
    // 처리 중인 서버가 살아 있다는 표시. 오래되면 서버가 꺼진 것으로 본다
    @Column
    private LocalDateTime heartbeatAt;
    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    private LocalDate createdDate;
}
