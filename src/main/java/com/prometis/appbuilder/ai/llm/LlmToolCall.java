package com.prometis.appbuilder.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * @param arguments JSON 객체. 모델이 만든 인자를 읽을 수 없으면 null
 */
public record LlmToolCall(String id, String name, JsonNode arguments) {
}
