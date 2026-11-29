package com.prometis.appbuilder.app.executor.script;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * application.yml 의 platform.script 설정.
 *
 * @param timeout 스크립트(메시지 처리, 코드 노드, 조건분기 판정식) 한 번의 최대 실행 시간.
 *                넘으면 스크립트를 중단하고 실패로 돌려준다. 비우면 기본값(5초), 0 이하면 제한하지 않는다
 */
@ConfigurationProperties(prefix = "platform.script")
public record ScriptProperties(Duration timeout) {
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

    public ScriptProperties {
        if(timeout == null) {
            timeout = DEFAULT_TIMEOUT;
        }
    }

    public static ScriptProperties defaults() {
        return new ScriptProperties(null);
    }

    public boolean hasTimeout() {
        return !timeout.isZero() && !timeout.isNegative();
    }
}
