package com.prometis.appbuilder.ai.llm;

import java.util.List;

/**
 * LLM 업체 하나. 업체마다 요청 형식과 도구 호출 방식이 다르므로 대화 내역은 LlmSession 안에서 그 업체의 형식 그대로 들고 간다.
 */
public interface LlmClient {
    LlmProvider provider();

    /**
     * 이 키로 쓸 수 있는 모델 ID. 키가 맞는지 확인하는 데도 쓴다.
     *
     * @throws LlmException 키가 틀렸거나 업체에 연결하지 못했을 때
     */
    List<String> listModels(String apiKey);

    LlmSession open(LlmRequest request);
}
