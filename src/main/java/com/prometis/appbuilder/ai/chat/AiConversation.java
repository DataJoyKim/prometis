package com.prometis.appbuilder.ai.chat;

import jakarta.persistence.*;
import lombok.*;

import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 화면 하나에서 사용자 한 명이 AI 와 나누는 대화와, 아직 적용하지 않은 초안. 새 대화를 시작하면 지우고 다시 만든다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "ai_conversation", uniqueConstraints = {
        @UniqueConstraint(name = "AI_CONVERSATION_UQ", columnNames = {"applicationId", "objectCode", "userId"})})
// 잠그기 전에 읽은 값으로 다른 요청이 바꾼 컬럼을 덮어쓰지 않게 바뀐 컬럼만 쓴다
@DynamicUpdate
@Entity
public class AiConversation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false, length = 100)
    private String objectCode;
    @Column(nullable = false)
    private Long userId;
    // AiDraft JSON. 초안이 없으면 null
    @Lob
    @Column
    private String draft;
    // 마지막으로 쓴 날. 보관 기간 정리(AiConversationCleaner)가 본다
    @Column(nullable = false)
    private LocalDate usedDate;

    // 마지막으로 쓴 시각. 임시 대화의 남은 시간을 센다
    @Column
    private LocalDateTime lastUsedAt;
    // 임시 대화 (짧게 두고 지운다). 비어 있으면 보관하는 대화
    @Column
    private Boolean temporary;

    public boolean isTemporary() {
        return Boolean.TRUE.equals(temporary);
    }

    public void use(LocalDateTime now) {
        this.usedDate = now.toLocalDate();
        this.lastUsedAt = now;
    }

    public void keepTemporarily() {
        this.temporary = true;
    }
}
