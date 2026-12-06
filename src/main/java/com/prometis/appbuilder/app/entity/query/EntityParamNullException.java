package com.prometis.appbuilder.app.entity.query;

/**
 * null 을 허용하지 않는 컬럼(null 처리유형 = 예외처리)의 값이 비어 있다.
 */
public class EntityParamNullException extends FailedQueryGenerationException {
    public EntityParamNullException() {
        super();
    }

    public EntityParamNullException(String columnName) {
        super("null 값을 허용하지 않는 컬럼 " + columnName + " 의 값이 비어 있습니다.");
    }
}
