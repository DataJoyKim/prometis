package com.prometis.appbuilder.app.entity.query;

/**
 * 엔티티 쿼리를 만들 수 없다 (IN 행의 값이나 엔티티 설정이 맞지 않음). 메시지는 노드 실행 결과의 실패 이유로 그대로 보여준다.
 */
public class FailedQueryGenerationException extends RuntimeException {
    public FailedQueryGenerationException() {
        super();
    }

    public FailedQueryGenerationException(String message) {
        super(message);
    }
}
