package com.prometis.appbuilder.app.datasource;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * application.yml 의 platform.datasource 설정. 콘솔 [갱신] 으로 데이터소스를 바꿔 넣을 때 쓴다.
 *
 * @param retireTimeout 바뀌었거나 삭제된 옛 커넥션 풀이, 빌려간 커넥션이 돌아오기를 기다리는 최대 시간.
 *                      지나면 남은 커넥션째로 닫으므로 그보다 오래 걸리는 SQL/REST 호출은 끊긴다.
 *                      비우면 60초, 0 이하면 끝없이 기다린다 (돌아오지 않는 커넥션이 있으면 옛 풀이 계속 남는다)
 * @param warmupTimeout DB 갱신 때 새 풀을 바꿔 넣기 전에 minimumIdle 개수만큼 연결이 차기를 기다리는 최대 시간.
 *                      바꾼 직후 몰리는 요청이 새 연결을 맺느라 늦어지지 않게 한다. 지나면 덜 찬 채로 바꿔 넣는다(나머지는 풀이 계속 채운다).
 *                      비우면 10초, 0 이하면 기다리지 않는다
 */
@ConfigurationProperties(prefix = "platform.datasource")
public record DataSourceRefreshProperties(Duration retireTimeout, Duration warmupTimeout) {
    public static final Duration DEFAULT_RETIRE_TIMEOUT = Duration.ofSeconds(60);
    public static final Duration DEFAULT_WARMUP_TIMEOUT = Duration.ofSeconds(10);

    public DataSourceRefreshProperties {
        if(retireTimeout == null) {
            retireTimeout = DEFAULT_RETIRE_TIMEOUT;
        }
        if(warmupTimeout == null) {
            warmupTimeout = DEFAULT_WARMUP_TIMEOUT;
        }
    }

    public static DataSourceRefreshProperties defaults() {
        return new DataSourceRefreshProperties(null, null);
    }
}
