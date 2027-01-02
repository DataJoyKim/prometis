package com.prometis.appbuilder.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.time.Duration;

/**
 * application.yml 의 platform.ai 설정 (화면빌더 AI Chat).
 * API 키와 모델은 여기가 아니라 애플리케이션마다 화면빌더의 AI 설정에서 등록한다.
 *
 * @param maxSteps          질문 하나에 모델을 부를 수 있는 최대 횟수 (도구를 쓸 때마다 한 번씩 더 부른다)
 * @param runTimeout        질문 하나의 전체 시간 제한
 * @param maxConcurrentRuns 이 서버에서 동시에 처리하는 질문 수. 넘으면 잠시 뒤에 다시 하라고 알린다
 * @param maxOutputTokens   모델을 한 번 부를 때의 최대 출력 토큰 (Claude)
 * @param claudeEffort      Claude 의 effort (low / medium / high / xhigh / max)
 * @param maxMessageLength  질문 하나의 최대 글자 수
 * @param historyMessages   모델에 함께 보낼 지난 대화 수
 * @param conversationRetentionDays 대화 보관: 이 날수가 지난 대화를 지운다
 * @param temporaryRetention 임시 대화: 마지막으로 쓴 뒤 이 시간이 지나면 대화와 초안을 지운다
 * @param maxDocumentSize    첨부 문서 한 개의 최대 크기
 * @param maxDocuments       대화 하나에 첨부할 수 있는 문서 수
 * @param maxDocumentLength  문서 한 개에서 읽는 최대 글자 수. 넘는 뒷부분은 읽지 않는다
 */
@ConfigurationProperties(prefix = "platform.ai")
public record AiProperties(Integer maxSteps, Duration runTimeout, Integer maxConcurrentRuns, Long maxOutputTokens, String claudeEffort,
                           Integer maxMessageLength, Integer historyMessages,
                           String anthropicBaseUrl, String openaiBaseUrl, String geminiBaseUrl,
                           Integer conversationRetentionDays, Duration temporaryRetention,
                           DataSize maxDocumentSize, Integer maxDocuments, Integer maxDocumentLength) {
    public AiProperties {
        if(maxSteps == null || maxSteps <= 0) maxSteps = 60;
        if(runTimeout == null || runTimeout.isZero() || runTimeout.isNegative()) runTimeout = Duration.ofMinutes(15);
        if(maxConcurrentRuns == null || maxConcurrentRuns <= 0) maxConcurrentRuns = 20;
        if(maxOutputTokens == null || maxOutputTokens <= 0) maxOutputTokens = 64_000L;
        if(claudeEffort == null || claudeEffort.isBlank()) claudeEffort = "medium";
        if(maxMessageLength == null || maxMessageLength <= 0) maxMessageLength = 10_000;
        if(historyMessages == null || historyMessages < 0) historyMessages = 20;
        if(anthropicBaseUrl == null || anthropicBaseUrl.isBlank()) anthropicBaseUrl = "https://api.anthropic.com";
        if(openaiBaseUrl == null || openaiBaseUrl.isBlank()) openaiBaseUrl = "https://api.openai.com/v1";
        if(geminiBaseUrl == null || geminiBaseUrl.isBlank()) geminiBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai";
        if(conversationRetentionDays == null || conversationRetentionDays <= 0) conversationRetentionDays = 30;
        if(temporaryRetention == null || temporaryRetention.isZero() || temporaryRetention.isNegative()) temporaryRetention = Duration.ofHours(1);
        if(maxDocumentSize == null || maxDocumentSize.toBytes() <= 0) maxDocumentSize = DataSize.ofMegabytes(20);
        if(maxDocuments == null || maxDocuments <= 0) maxDocuments = 5;
        if(maxDocumentLength == null || maxDocumentLength <= 0) maxDocumentLength = 500_000;
    }
}
