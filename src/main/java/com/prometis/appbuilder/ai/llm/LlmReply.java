package com.prometis.appbuilder.ai.llm;

import java.util.List;

public record LlmReply(String text, List<LlmToolCall> toolCalls, Stop stop, long inputTokens, long outputTokens) {
    public enum Stop {
        /** 답을 마쳤다 */
        END,
        /** 도구 결과를 기다린다. 이때만 도구를 실행한다 */
        TOOLS,
        /** 출력 한도나 문맥 한도에 걸려 잘렸다 */
        LENGTH,
        /** 업체의 안전 정책으로 거절했다 */
        REFUSED
    }
}
