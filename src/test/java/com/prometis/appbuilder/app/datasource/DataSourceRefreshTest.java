package com.prometis.appbuilder.app.datasource;

import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseMeta;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.datasource.database.DatabaseKind;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServer;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServerRegister;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import javax.sql.DataSource;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 콘솔 [갱신] 으로 데이터소스를 바꿔 넣을 때: 연결이 안 되면 기존 것을 두고, 바뀐 옛 자원은 쓰던 연결이 돌아온 뒤 닫는다.
 */
class DataSourceRefreshTest {
    private static final String APP = "refresh-test";

    @AfterEach
    void tearDown() {
        DataSourceDatabaseRegister.closeAll();
        DataSourceRestServerRegister.closeAll();
    }

    @Test
    void retirerWaitsUntilIdleBeforeClosing() throws Exception {
        AtomicBoolean idle = new AtomicBoolean(false);
        AtomicInteger closed = new AtomicInteger();

        DataSourceRetirer.retire("test", idle::get, closed::incrementAndGet);

        Thread.sleep(1500);
        assertEquals(0, closed.get(), "빌려간 연결이 남아 있으면 닫지 않는다");

        idle.set(true);
        waitUntil(() -> closed.get() == 1, 3000);
        assertEquals(1, closed.get(), "연결이 돌아오면 한 번 닫는다");
    }

    @Test
    void retirerClosesAfterRetireTimeoutEvenIfBusy() throws Exception {
        DataSourceRetirer.configure(java.time.Duration.ofSeconds(1));
        try {
            AtomicInteger closed = new AtomicInteger();
            DataSourceRetirer.retire("test", () -> false, closed::incrementAndGet);

            waitUntil(() -> closed.get() == 1, 4000);
            assertEquals(1, closed.get(), "retire-timeout 이 지나면 사용 중이어도 닫는다");
        }
        finally {
            DataSourceRetirer.configure(DataSourceRefreshProperties.DEFAULT_RETIRE_TIMEOUT);
        }
    }

    @Test
    void retirerWaitsForeverWhenTimeoutIsZero() throws Exception {
        DataSourceRetirer.configure(java.time.Duration.ZERO);
        AtomicBoolean idle = new AtomicBoolean(false);
        AtomicInteger closed = new AtomicInteger();
        try {
            DataSourceRetirer.retire("test", idle::get, closed::incrementAndGet);

            Thread.sleep(2500);
            assertEquals(0, closed.get(), "0 이면 시간이 지나도 닫지 않는다");
        }
        finally {
            idle.set(true); // 남은 작업을 끝낸다
            DataSourceRetirer.configure(DataSourceRefreshProperties.DEFAULT_RETIRE_TIMEOUT);
        }
        waitUntil(() -> closed.get() == 1, 3000);
        assertEquals(1, closed.get());
    }

    @Test
    void databaseRefreshKeepsPreviousPoolWhenConnectionFails() {
        DataSourceDatabaseMeta meta = unreachableDatabase("DB1");
        DataSourceDatabaseRegister.initialize(List.of(meta));
        DataSource previous = DataSourceDatabaseRegister.getDataSource(LookupKey.generateKey(APP, "DB1"));
        assertNotNull(previous);

        DataSourceRegisterException error = assertThrows(DataSourceRegisterException.class,
                () -> DataSourceDatabaseRegister.registry(meta));

        assertTrue(error.getMessage().contains("기존 연결을 그대로"), error.getMessage());
        assertSame(previous, DataSourceDatabaseRegister.getDataSource(LookupKey.generateKey(APP, "DB1")));
        assertFalse(((HikariDataSource) previous).isClosed());
    }

    @Test
    void databaseRefreshRejectsInvalidSettings() {
        DataSourceDatabaseMeta meta = DataSourceDatabaseMeta.builder()
                .applicationId(APP).dataSourceName("DB2").databaseKind(DatabaseKind.MYSQL)
                .url("jdbc:mysql://127.0.0.1:1/none")
                .build(); // 풀 크기 등이 비어 있다

        assertThrows(DataSourceRegisterException.class, () -> DataSourceDatabaseRegister.registry(meta));
        assertNull(DataSourceDatabaseRegister.getDataSource(LookupKey.generateKey(APP, "DB2")));
    }

    @Test
    void databaseUnregisterClosesPool() {
        DataSourceDatabaseRegister.initialize(List.of(unreachableDatabase("DB3")));
        HikariDataSource previous = (HikariDataSource) DataSourceDatabaseRegister.getDataSource(LookupKey.generateKey(APP, "DB3"));

        DataSourceDatabaseRegister.unregister(APP, "DB3");

        assertNull(DataSourceDatabaseRegister.getDataSource(LookupKey.generateKey(APP, "DB3")));
        assertTrue(previous.isClosed(), "한 번도 연결하지 않은 풀은 바로 닫는다");
        assertEquals(Boolean.FALSE, DataSourceDatabaseRegister.status(APP, "DB3").get("registered"));
    }

    @Test
    void restServerRefreshReplacesAndUnregisterRemoves() {
        DataSourceRestServer meta = DataSourceRestServer.builder()
                .applicationId(APP).dataSourceName("API1").baseUrl("http://127.0.0.1:1")
                .connectTimeout(500).connectRequestTimeout(500).connectionMaxTotal(5).connectionDefaultMaxPerRoute(5)
                .build();
        DataSourceRestServerRegister.initialize(List.of(meta));
        RestClient previous = DataSourceRestServerRegister.getDataSource(LookupKey.generateKey(APP, "API1"));

        DataSourceRestServerRegister.registry(meta);

        RestClient current = DataSourceRestServerRegister.getDataSource(LookupKey.generateKey(APP, "API1"));
        assertNotNull(current);
        assertNotSame(previous, current);
        assertEquals(0, DataSourceRestServerRegister.status(APP, "API1").get("leasedConnections"));

        DataSourceRestServerRegister.unregister(APP, "API1");
        assertNull(DataSourceRestServerRegister.getDataSource(LookupKey.generateKey(APP, "API1")));
    }

    private static DataSourceDatabaseMeta unreachableDatabase(String name) {
        // 1번 포트는 열려 있지 않아 연결이 바로 거부된다
        return DataSourceDatabaseMeta.builder()
                .applicationId(APP).dataSourceName(name).databaseKind(DatabaseKind.MYSQL)
                .url("jdbc:mysql://127.0.0.1:1/none").username("u").password("p")
                .maximumPoolSize(2).minimumIdle(0).connectionTimeout(1000).validationTimeout(500)
                .build();
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition, long timeoutMillis) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMillis;
        while(!condition.getAsBoolean() && System.currentTimeMillis() < end) {
            Thread.sleep(50);
        }
    }
}
