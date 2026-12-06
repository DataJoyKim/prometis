package com.prometis.appbuilder.app.datasource.restserver;

import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.core5.io.CloseMode;
import org.springframework.web.client.RestClient;

/**
 * 등록된 REST 서버 하나: 실행 코드가 쓰는 RestClient 와, 닫을 때 필요한 HttpClient·커넥션 풀.
 */
public record RestServerConnection(
        RestClient restClient,
        CloseableHttpClient httpClient,
        PoolingHttpClientConnectionManager connectionManager
) {
    /** 빌려간(요청 중인) 커넥션이 없으면 true */
    public boolean isIdle() {
        return connectionManager.getTotalStats().getLeased() == 0;
    }

    public void close() {
        httpClient.close(CloseMode.GRACEFUL);
    }
}
