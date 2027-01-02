package com.prometis.appbuilder.ai.chat;

import jakarta.persistence.*;
import lombok.*;

/**
 * 사용자가 AI Chat 에서 마지막으로 고른 보관 방식. 새 대화를 이 방식으로 시작한다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "ai_user_preference", uniqueConstraints = {
        @UniqueConstraint(name = "AI_USER_PREFERENCE_UQ", columnNames = {"applicationId", "userId"})})
@Entity
public class AiUserPreference {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false)
    private Long userId;
    @Column(nullable = false)
    private Boolean temporary;
}
