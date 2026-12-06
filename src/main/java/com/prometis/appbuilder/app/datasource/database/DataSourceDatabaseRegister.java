package com.prometis.appbuilder.app.datasource.database;

import com.prometis.appbuilder.app.datasource.DataSourceRefreshProperties;
import com.prometis.appbuilder.app.datasource.DataSourceRegisterException;
import com.prometis.appbuilder.app.datasource.DataSourceRetirer;
import com.prometis.appbuilder.app.datasource.LookupKey;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 콘솔에서 정의한 데이터베이스의 커넥션 풀(HikariDataSource)을 (애플리케이션ID, 데이터소스명) 으로 들고 있다.
 * 갱신은 새 풀을 만들어 연결을 확인하고 minimumIdle 만큼 연결을 채운(warm-up) 뒤에 바꿔 넣고,
 * 바뀐 옛 풀은 빌려간 커넥션이 돌아오면 닫는다({@link DataSourceRetirer}).
 * 확인에 실패하면 기존 풀을 그대로 둔다.
 */
@Slf4j
public class DataSourceDatabaseRegister {
    private static final long WARMUP_POLL_MILLIS = 50;

    private static Map<LookupKey, DataSource> dataSourceMap = new ConcurrentHashMap<>();
    private static volatile Duration warmupTimeout = DataSourceRefreshProperties.DEFAULT_WARMUP_TIMEOUT;

    /** 서버 기동 때 application.yml 값으로 바꾼다 (DataSourceInitializer) */
    public static void configure(Duration warmup) {
        warmupTimeout = warmup == null ? DataSourceRefreshProperties.DEFAULT_WARMUP_TIMEOUT : warmup;
    }

    public static void initialize(List<DataSourceDatabaseMeta> metadataList) {
        Map<LookupKey, DataSource> previous = dataSourceMap;
        dataSourceMap = new ConcurrentHashMap<>();
        previous.forEach(DataSourceDatabaseRegister::retire);

        for(DataSourceDatabaseMeta meta : metadataList) {
            try {
                dataSourceMap.put(LookupKey.generateKey(meta.getApplicationId(), meta.getDataSourceName()), meta.createDataSource());
                log.info("BusinessDataSource - initialized businessDataSource : [{}]", meta.getDataSourceName());
            }
            catch (Exception e) {
                log.error("BusinessDataSource - initialize failed.. businessDataSource: [{}]", meta.getDataSourceName());
                log.error("error", e);
            }
        }
    }

    public static Map<LookupKey, DataSource> getDataSourceMap() {
        return dataSourceMap;
    }

    public static DataSource getDataSource(LookupKey lookupKey) {
        return dataSourceMap.get(lookupKey);
    }

    /**
     * 정의대로 새 풀을 만들고, 연결해서 검증 쿼리가 돌아야 바꿔 넣는다.
     * 바꿔 넣기 전에 minimumIdle 만큼 연결이 찰 때까지 기다린다 (그동안은 기존 풀이 요청을 받는다).
     *
     * @throws DataSourceRegisterException 풀을 만들거나 연결하지 못함. 기존 풀은 그대로다
     */
    public static void registry(DataSourceDatabaseMeta meta) {
        LookupKey lookupKey = LookupKey.generateKey(meta.getApplicationId(), meta.getDataSourceName());

        DataSource dataSource;
        try {
            dataSource = meta.createDataSource();
        }
        catch (RuntimeException e) {
            throw new DataSourceRegisterException("설정값으로 커넥션 풀을 만들 수 없습니다. 입력값(풀 크기, 타임아웃, DB 종류)을 확인하세요. " + reason(e), e);
        }

        try {
            verify(meta, dataSource);
        }
        catch (Exception e) {
            closeQuietly(meta.getDataSourceName(), dataSource);
            throw new DataSourceRegisterException("연결하지 못해 반영하지 않았습니다. 기존 연결을 그대로 씁니다. " + reason(e), e);
        }

        warmUp(meta.getDataSourceName(), dataSource);

        DataSource previous = dataSourceMap.put(lookupKey, dataSource);
        log.info("BusinessDataSource - refreshed businessDataSource : [{}]", meta.getDataSourceName());
        if(previous != null && previous != dataSource) {
            retire(lookupKey, previous);
        }
    }

    /** 맵에서 빼고 풀을 닫는다 (데이터소스 삭제, 이름 변경) */
    public static void unregister(String applicationId, String dataSourceName) {
        LookupKey lookupKey = LookupKey.generateKey(applicationId, dataSourceName);
        DataSource previous = dataSourceMap.remove(lookupKey);
        if(previous != null) {
            retire(lookupKey, previous);
        }
    }

    /** 서버를 내릴 때 모든 풀을 바로 닫는다 */
    public static void closeAll() {
        Map<LookupKey, DataSource> previous = dataSourceMap;
        dataSourceMap = new ConcurrentHashMap<>();
        previous.forEach((lookupKey, dataSource) -> closeQuietly(lookupKey.getDataSourceName(), dataSource));
    }

    /**
     * 콘솔에 보여줄 풀 상태. 풀 객체를 그대로 내보내면 비밀번호 등 설정이 응답에 실리므로 숫자만 꺼낸다.
     * 풀이 아직 한 번도 연결하지 않았으면 커넥션 수는 null 이다.
     */
    public static Map<String, Object> status(String applicationId, String dataSourceName) {
        DataSource dataSource = dataSourceMap.get(LookupKey.generateKey(applicationId, dataSourceName));

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("registered", dataSource != null);
        if(dataSource instanceof HikariDataSource hikari) {
            HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
            status.put("activeConnections", pool == null ? null : pool.getActiveConnections());
            status.put("idleConnections", pool == null ? null : pool.getIdleConnections());
            status.put("totalConnections", pool == null ? null : pool.getTotalConnections());
            status.put("threadsAwaitingConnection", pool == null ? null : pool.getThreadsAwaitingConnection());
        }
        return status;
    }

    private static void verify(DataSourceDatabaseMeta meta, DataSource dataSource) throws Exception {
        Database database = DatabaseFactory.instance(meta.getDatabaseKind());
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeQuery(database.getValidationQuery()).close();
        }
    }

    /**
     * 새 풀은 검증할 때 연결 1개만 만든 상태다. 나머지는 Hikari 가 백그라운드에서 minimumIdle 까지 채우므로 그만큼 찰 때까지 기다린다.
     * 시간 안에 다 차지 않아도 실패로 보지 않고 덜 찬 채로 바꿔 넣는다 (연결 자체는 이미 확인했다).
     */
    static void warmUp(String label, DataSource dataSource) {
        Duration timeout = warmupTimeout;
        if(timeout.isZero() || timeout.isNegative() || !(dataSource instanceof HikariDataSource hikari)) {
            return;
        }

        HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
        if(pool == null) {
            return;
        }

        int target = Math.min(Math.max(hikari.getMinimumIdle(), 1), hikari.getMaximumPoolSize());
        long deadline = System.nanoTime() + timeout.toNanos();
        while(pool.getTotalConnections() < target) {
            if(System.nanoTime() - deadline >= 0) {
                log.warn("BusinessDataSource - [{}] 새 풀의 연결이 {} 안에 {}개까지 차지 않아 {}개인 채로 바꿔 넣습니다. (platform.datasource.warmup-timeout)",
                        label, timeout, target, pool.getTotalConnections());
                return;
            }
            try {
                Thread.sleep(WARMUP_POLL_MILLIS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        log.info("BusinessDataSource - [{}] warmed up {} connections", label, pool.getTotalConnections());
    }

    private static void retire(LookupKey lookupKey, DataSource dataSource) {
        String label = lookupKey.getApplicationId() + "/" + lookupKey.getDataSourceName();
        if(!(dataSource instanceof HikariDataSource hikari)) {
            return;
        }

        HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
        if(pool == null) {
            // 한 번도 연결하지 않은 풀: 빌려간 커넥션이 있을 수 없다
            DataSourceRetirer.closeNow(label, hikari::close);
            return;
        }

        // 쉬고 있는 커넥션은 바로 정리하고, 빌려간 것은 돌아오는 대로 닫히게 한다
        pool.softEvictConnections();
        DataSourceRetirer.retire(label, () -> pool.getActiveConnections() == 0, hikari::close);
    }

    private static void closeQuietly(String label, DataSource dataSource) {
        if(dataSource instanceof HikariDataSource hikari) {
            DataSourceRetirer.closeNow(label, hikari::close);
        }
    }

    private static String reason(Throwable e) {
        Throwable root = e;
        while(root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null || message.isBlank() ? "(" + root.getClass().getSimpleName() + ")" : "(" + message + ")";
    }
}
