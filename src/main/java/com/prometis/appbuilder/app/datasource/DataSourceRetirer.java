package com.prometis.appbuilder.app.datasource;

import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * 갱신으로 바뀌었거나 삭제된 데이터소스의 자원(커넥션 풀 등)을 정리한다.
 * 곧바로 닫으면 그 풀에서 커넥션을 빌려 실행 중이던 요청이 끊기므로, 빌려간 커넥션이 모두 돌아오거나
 * platform.datasource.retire-timeout 이 지날 때까지 기다렸다가 백그라운드에서 닫는다. 맵에서는 이미 빠졌으므로 새 요청은 새 자원을 쓴다.
 */
@Slf4j
public final class DataSourceRetirer {
    /** 빌려간 커넥션이 돌아오기를 기다리는 최대 시간. 지나면 남은 커넥션째로 닫는다. 0 이하면 끝없이 기다린다 */
    private static volatile Duration maxWait = DataSourceRefreshProperties.DEFAULT_RETIRE_TIMEOUT;
    private static final long POLL_MILLIS = 1000;

    private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "datasource-retirer");
        thread.setDaemon(true);
        return thread;
    });

    private DataSourceRetirer() {
    }

    /** 서버 기동 때 application.yml 값으로 바꾼다 (DataSourceInitializer) */
    public static void configure(Duration retireTimeout) {
        maxWait = retireTimeout == null ? DataSourceRefreshProperties.DEFAULT_RETIRE_TIMEOUT : retireTimeout;
    }

    public static Duration maxWait() {
        return maxWait;
    }

    /**
     * @param label 로그에 남길 이름
     * @param idle  빌려간 자원이 하나도 없으면 true
     * @param close 실제로 닫는 일. 예외는 로그만 남긴다
     */
    public static void retire(String label, BooleanSupplier idle, Runnable close) {
        Duration wait = maxWait;
        // 기다릴 끝이 없으면 deadline 은 쓰지 않는다
        Long deadline = (wait.isZero() || wait.isNegative()) ? null : System.nanoTime() + wait.toNanos();
        EXECUTOR.execute(() -> check(label, idle, close, deadline, wait));
    }

    private static void check(String label, BooleanSupplier idle, Runnable close, Long deadline, Duration wait) {
        boolean isIdle;
        try {
            isIdle = idle.getAsBoolean();
        }
        catch (RuntimeException e) {
            isIdle = true;
        }

        boolean expired = deadline != null && System.nanoTime() - deadline >= 0;
        if(isIdle || expired) {
            if(!isIdle) {
                log.warn("DataSource - [{}] 사용 중인 연결이 {} 안에 돌아오지 않아 남은 연결째로 닫습니다. (platform.datasource.retire-timeout)", label, wait);
            }
            closeNow(label, close);
            return;
        }

        EXECUTOR.schedule(() -> check(label, idle, close, deadline, wait), POLL_MILLIS, TimeUnit.MILLISECONDS);
    }

    public static void closeNow(String label, Runnable close) {
        try {
            close.run();
            log.info("DataSource - closed previous resource of [{}]", label);
        }
        catch (RuntimeException e) {
            log.warn("DataSource - failed to close previous resource of [{}]", label, e);
        }
    }
}
