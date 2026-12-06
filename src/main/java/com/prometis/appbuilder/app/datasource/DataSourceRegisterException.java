package com.prometis.appbuilder.app.datasource;

/**
 * 데이터소스를 실행 환경에 반영(갱신)하지 못했을 때. 이때는 기존에 등록된 것을 그대로 둔다.
 * 메시지는 콘솔에 그대로 보여준다.
 */
public class DataSourceRegisterException extends RuntimeException {
    public DataSourceRegisterException(String message, Throwable cause) {
        super(message, cause);
    }
}
