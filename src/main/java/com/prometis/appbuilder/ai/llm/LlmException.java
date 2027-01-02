package com.prometis.appbuilder.ai.llm;

/**
 * LLM 업체 호출 실패. 메시지는 사용자에게 그대로 보여준다.
 */
public class LlmException extends RuntimeException {
    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }

    static LlmException ofStatus(LlmProvider provider, int status, String detail, Throwable cause) {
        String reason = switch (status) {
            case 401 -> "API 키가 올바르지 않습니다. AI 설정에서 키를 확인해주세요.";
            case 402 -> "크레딧이 부족합니다. 업체 콘솔에서 결제 상태를 확인해주세요.";
            case 403 -> "이 API 키로는 쓸 수 없는 기능이나 모델입니다.";
            case 404 -> "모델을 찾을 수 없습니다. AI 설정에서 모델을 확인해주세요.";
            case 429 -> "사용량 한도를 넘었습니다. 잠시 뒤에 다시 하거나 업체 콘솔에서 한도를 확인해주세요.";
            default -> status >= 500 ? "업체 서버에 일시적인 문제가 있습니다. 잠시 뒤에 다시 시도해주세요." : "요청이 거절되었습니다.";
        };
        String suffix = detail == null || detail.isBlank() ? "" : " (" + (detail.length() > 300 ? detail.substring(0, 300) + "…" : detail) + ")";
        return new LlmException(provider.label() + ": " + reason + suffix, cause);
    }
}
