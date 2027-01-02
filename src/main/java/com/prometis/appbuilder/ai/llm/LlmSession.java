package com.prometis.appbuilder.ai.llm;

import java.util.List;
import java.util.function.Consumer;

/**
 * 질문 하나를 처리하는 동안의 대화. 내역은 뒤에 붙이기만 하고 고치지 않는다
 * (업체가 돌려준 추론 블록은 그 대화가 그대로일 때만 다시 보낼 수 있다).
 */
public interface LlmSession extends AutoCloseable {
    /**
     * @param onText 답이 만들어지는 대로 글자 조각을 받는다
     */
    LlmReply sendUser(String text, Consumer<String> onText);

    /** 직전 응답의 도구 호출 결과를 빠짐없이 한 번에 보낸다 */
    LlmReply sendToolResults(List<LlmToolResult> results, Consumer<String> onText);

    @Override
    void close();
}
