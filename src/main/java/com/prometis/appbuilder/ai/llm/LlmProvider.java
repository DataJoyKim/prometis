package com.prometis.appbuilder.ai.llm;

import com.prometis.appbuilder.ai.AiException;

/**
 * AI Chat 이 쓸 수 있는 LLM 업체. defaultModel 이 없으면 관리자가 모델을 직접 고른다.
 */
public enum LlmProvider {
    ANTHROPIC("Anthropic (Claude)", "claude-opus-5-6"),
    OPENAI("OpenAI", null),
    GEMINI("Google Gemini", null);

    private final String label;
    private final String defaultModel;

    LlmProvider(String label, String defaultModel) {
        this.label = label;
        this.defaultModel = defaultModel;
    }

    public String label() {
        return label;
    }

    public String defaultModel() {
        return defaultModel;
    }

    public static LlmProvider of(String name) {
        for(LlmProvider provider : values()) {
            if(provider.name().equals(name)) {
                return provider;
            }
        }
        throw AiException.badRequest("지원하지 않는 AI 업체입니다. [" + name + "]");
    }
}
