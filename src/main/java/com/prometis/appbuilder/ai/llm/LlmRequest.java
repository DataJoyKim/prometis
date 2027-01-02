package com.prometis.appbuilder.ai.llm;

import java.util.List;

/**
 * @param history 지난 대화. 사용자 -> AI 순서로 번갈아 있고 사용자부터 시작한다
 */
public record LlmRequest(String apiKey, String model, String system, List<Turn> history, List<LlmTool> tools) {
    public record Turn(boolean user, String text) {
    }
}
