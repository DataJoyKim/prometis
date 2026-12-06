package com.prometis.appbuilder.app.datasource.restserver;

import com.prometis.appbuilder.app.datasource.DataSourceRegisterException;
import com.prometis.appbuilder.app.datasource.DataSourceRetirer;
import com.prometis.appbuilder.app.datasource.LookupKey;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 콘솔에서 정의한 REST 서버의 RestClient 를 (애플리케이션ID, 데이터소스명) 으로 들고 있다.
 * RestClient 마다 HTTP 커넥션 풀이 있으므로, 갱신으로 바뀌거나 삭제된 것은 요청 중인 연결이 끝나면 닫는다({@link DataSourceRetirer}).
 */
@Slf4j
public class DataSourceRestServerRegister {
    private static Map<LookupKey, RestServerConnection> connectionMap = new ConcurrentHashMap<>();

    public static void initialize(List<DataSourceRestServer> metadataList) {
        Map<LookupKey, RestServerConnection> previous = connectionMap;
        connectionMap = new ConcurrentHashMap<>();
        previous.forEach(DataSourceRestServerRegister::retire);

        for(DataSourceRestServer meta : metadataList) {
            try {
                connectionMap.put(LookupKey.generateKey(meta.getApplicationId(), meta.getDataSourceName()), meta.createConnection());
                log.info("BusinessDataSource - initialized businessDataSource : [{}]", meta.getDataSourceName());
            }
            catch (Exception e) {
                log.error("BusinessDataSource - initialize failed.. businessDataSource: [{}]", meta.getDataSourceName());
                log.error("error", e);
            }
        }
    }

    /** 등록된 RestClient 들 (읽기 전용 사본) */
    public static Map<LookupKey, RestClient> getDataSourceMap() {
        Map<LookupKey, RestClient> clients = new HashMap<>();
        connectionMap.forEach((key, connection) -> clients.put(key, connection.restClient()));
        return clients;
    }

    public static RestClient getDataSource(LookupKey lookupKey) {
        RestServerConnection connection = connectionMap.get(lookupKey);
        return connection == null ? null : connection.restClient();
    }

    /**
     * @throws DataSourceRegisterException 설정값으로 클라이언트를 만들지 못함. 기존 것은 그대로다
     */
    public static void registry(DataSourceRestServer meta) {
        LookupKey lookupKey = LookupKey.generateKey(meta.getApplicationId(), meta.getDataSourceName());

        RestServerConnection connection;
        try {
            connection = meta.createConnection();
        }
        catch (RuntimeException e) {
            throw new DataSourceRegisterException("설정값으로 REST 클라이언트를 만들 수 없습니다. 입력값(Base URL, 타임아웃, 커넥션 수)을 확인하세요. 기존 연결을 그대로 씁니다."
                    + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")"), e);
        }

        RestServerConnection previous = connectionMap.put(lookupKey, connection);
        log.info("BusinessDataSource - refreshed businessDataSource : [{}]", meta.getDataSourceName());
        if(previous != null && previous != connection) {
            retire(lookupKey, previous);
        }
    }

    /** 맵에서 빼고 커넥션 풀을 닫는다 (데이터소스 삭제, 이름 변경) */
    public static void unregister(String applicationId, String dataSourceName) {
        LookupKey lookupKey = LookupKey.generateKey(applicationId, dataSourceName);
        RestServerConnection previous = connectionMap.remove(lookupKey);
        if(previous != null) {
            retire(lookupKey, previous);
        }
    }

    /** 서버를 내릴 때 모두 바로 닫는다 */
    public static void closeAll() {
        Map<LookupKey, RestServerConnection> previous = connectionMap;
        connectionMap = new ConcurrentHashMap<>();
        previous.forEach((lookupKey, connection) -> DataSourceRetirer.closeNow(label(lookupKey), connection::close));
    }

    /** 콘솔에 보여줄 상태. RestClient 객체를 그대로 내보내지 않는다 */
    public static Map<String, Object> status(String applicationId, String dataSourceName) {
        RestServerConnection connection = connectionMap.get(LookupKey.generateKey(applicationId, dataSourceName));

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("registered", connection != null);
        if(connection != null) {
            var stats = connection.connectionManager().getTotalStats();
            status.put("leasedConnections", stats.getLeased());
            status.put("availableConnections", stats.getAvailable());
            status.put("pendingRequests", stats.getPending());
        }
        return status;
    }

    private static void retire(LookupKey lookupKey, RestServerConnection connection) {
        DataSourceRetirer.retire(label(lookupKey), connection::isIdle, connection::close);
    }

    private static String label(LookupKey lookupKey) {
        return lookupKey.getApplicationId() + "/" + lookupKey.getDataSourceName();
    }
}
