package com.prometis.appbuilder.ai.setting;

import com.prometis.appbuilder.ai.llm.LlmProvider;
import jakarta.persistence.*;
import lombok.*;

/**
 * 애플리케이션별 AI 설정 (화면빌더 AI Chat). 행이 없으면 AI Chat 을 쓸 수 없다.
 * API 키는 암호화해서 넣고(DeployTokenCipher) 화면에는 앞뒤 몇 글자(keyHint)만 보여준다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "ai_setting", uniqueConstraints = {@UniqueConstraint(name = "AI_SETTING_UQ", columnNames = {"applicationId"})})
@Entity
public class AiSetting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    // LlmProvider 이름
    @Column(nullable = false, length = 20)
    private String provider;
    @Column(nullable = false, length = 200)
    private String model;
    @Column(nullable = false, length = 2000)
    private String encryptedApiKey;
    @Column(length = 30)
    private String keyHint;
    // 사용자가 대화를 보관하지 못하게 한다 (임시 대화만). 비어 있으면 사용자가 고른다
    @Column
    private Boolean temporaryOnly;

    public boolean isTemporaryOnly() {
        return Boolean.TRUE.equals(temporaryOnly);
    }

    public void change(LlmProvider provider, String model, String encryptedApiKey, String keyHint, boolean temporaryOnly) {
        this.provider = provider.name();
        this.model = model;
        this.encryptedApiKey = encryptedApiKey;
        this.keyHint = keyHint;
        this.temporaryOnly = temporaryOnly;
    }
}
