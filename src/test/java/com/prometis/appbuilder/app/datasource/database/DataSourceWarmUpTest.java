package com.prometis.appbuilder.app.datasource.database;

import com.prometis.appbuilder.app.datasource.DataSourceRefreshProperties;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DB [갱신] 때 새 풀을 바꿔 넣기 전에 minimumIdle 만큼 연결을 채우는지. 외부 DB 없이 H2 메모리 DB 풀로 본다.
 */
class DataSourceWarmUpTest {
    private HikariDataSource dataSource;

    @AfterEach
    void tearDown() {
        DataSourceDatabaseRegister.configure(DataSourceRefreshProperties.DEFAULT_WARMUP_TIMEOUT);
        if(dataSource != null) {
            dataSource.close();
        }
    }

    @Test
    void fillsMinimumIdleBeforeReturning() throws Exception {
        dataSource = startedPool(4, 6);
        DataSourceDatabaseRegister.configure(Duration.ofSeconds(10));

        DataSourceDatabaseRegister.warmUp("warmup-test", dataSource);

        assertTrue(dataSource.getHikariPoolMXBean().getTotalConnections() >= 4,
                "minimumIdle(4) 만큼 차 있어야 한다: " + dataSource.getHikariPoolMXBean().getTotalConnections());
    }

    @Test
    void skipsWhenDisabled() throws Exception {
        dataSource = startedPool(4, 6);
        DataSourceDatabaseRegister.configure(Duration.ZERO);

        long startedAt = System.nanoTime();
        DataSourceDatabaseRegister.warmUp("warmup-test", dataSource);

        assertTrue(Duration.ofNanos(System.nanoTime() - startedAt).toMillis() < 50, "0 이면 기다리지 않는다");
    }

    @Test
    void givesUpAfterTimeout() throws Exception {
        dataSource = startedPool(4, 6);
        DataSourceDatabaseRegister.configure(Duration.ofMillis(1));

        // 시간이 지나도 예외 없이 돌아온다 (덜 찬 채로 바꿔 넣는다)
        assertDoesNotThrow(() -> DataSourceDatabaseRegister.warmUp("warmup-test", dataSource));
    }

    // 갱신 때처럼 연결을 한 번 꺼내 풀을 띄운 상태
    private static HikariDataSource startedPool(int minimumIdle, int maximumPoolSize) throws Exception {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setJdbcUrl("jdbc:h2:mem:warmup" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        dataSource.setMinimumIdle(minimumIdle);
        dataSource.setMaximumPoolSize(maximumPoolSize);
        try (Connection ignored = dataSource.getConnection()) {
            // 풀 시작
        }
        return dataSource;
    }
}
