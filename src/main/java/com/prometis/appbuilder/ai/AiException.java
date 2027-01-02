package com.prometis.appbuilder.ai;

import lombok.Getter;

/**
 * 화면에 그대로 보여줄 오류. status 는 응답 HTTP 상태다.
 */
@Getter
public class AiException extends RuntimeException {
    private final int status;

    public AiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public static AiException badRequest(String message) {
        return new AiException(400, message);
    }

    public static AiException forbidden(String message) {
        return new AiException(403, message);
    }

    public static AiException conflict(String message) {
        return new AiException(409, message);
    }
}
