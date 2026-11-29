package com.prometis.appbuilder.app.executor.script;

import java.time.Duration;

/**
 * 스크립트가 platform.script.timeout 을 넘겨 중단됐다.
 */
public class ScriptEngineTimeoutException extends ScriptEngineExecuteException {
    public ScriptEngineTimeoutException(Duration timeout) {
        super("스크립트 실행 시간 제한(" + format(timeout) + ")을 넘겨 중단했습니다. 무한 반복이 없는지 확인하세요.");
    }

    private static String format(Duration timeout) {
        long millis = timeout.toMillis();
        return millis % 1000 == 0 ? (millis / 1000) + "초" : millis + "ms";
    }
}
