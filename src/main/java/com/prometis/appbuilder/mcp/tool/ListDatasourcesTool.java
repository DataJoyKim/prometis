package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseMeta;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseMetaRepository;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.datasource.filestorage.DataSourceFileStorage;
import com.prometis.appbuilder.app.datasource.filestorage.DataSourceFileStorageRepository;
import com.prometis.appbuilder.app.datasource.notification.NotificationProvider;
import com.prometis.appbuilder.app.datasource.notification.NotificationProviderRepository;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServer;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServerRepository;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import com.prometis.appbuilder.mcp.token.McpSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 이 애플리케이션의 데이터소스 이름과 종류. 접속 주소, 계정, 옵션은 돌려주지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ListDatasourcesTool implements McpTool {
    private final DataSourceDatabaseMetaRepository databaseRepository;
    private final DataSourceRestServerRepository restServerRepository;
    private final DataSourceFileStorageRepository fileStorageRepository;
    private final NotificationProviderRepository notificationProviderRepository;
    private final McpSettingService settingService;

    @Override
    public String name() {
        return "list_datasources";
    }

    @Override
    public String title() {
        return "데이터소스 목록";
    }

    @Override
    public String description() {
        return "이 연결의 애플리케이션에 등록된 데이터소스(데이터베이스, REST 서버, 알림 공급자, 파일 저장소)의 이름과 종류. "
                + "쿼리·엔티티·REST 클라이언트·알림의 dataSourceName 에 쓸 이름을 확인한다. 접속 정보는 돌려주지 않는다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(), List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String applicationId = principal.applicationId();
        StringBuilder out = new StringBuilder("# ").append(applicationId).append(" 데이터소스\n");

        out.append("\n## 데이터베이스 (쿼리·엔티티의 dataSourceName)\n\n");
        List<DataSourceDatabaseMeta> databases = databaseRepository.findByApplicationId(applicationId).stream()
                .sorted(Comparator.comparing(DataSourceDatabaseMeta::getDataSourceName)).toList();
        if(databases.isEmpty()) {
            out.append("(없음)\n");
        }
        for(DataSourceDatabaseMeta meta : databases) {
            boolean registered = Boolean.TRUE.equals(DataSourceDatabaseRegister.status(applicationId, meta.getDataSourceName()).get("registered"));
            out.append("- `").append(meta.getDataSourceName()).append("` : ").append(nullToEmpty(meta.getDisplayName()))
                    .append(" (").append(meta.getDatabaseKind()).append(registered ? "" : ", 연결 안 됨").append(")\n");
        }

        out.append("\n## REST 서버 (REST 클라이언트의 dataSourceName)\n\n");
        List<DataSourceRestServer> restServers = restServerRepository.findByApplicationId(applicationId).stream()
                .sorted(Comparator.comparing(DataSourceRestServer::getDataSourceName)).toList();
        if(restServers.isEmpty()) {
            out.append("(없음)\n");
        }
        restServers.forEach(server -> out.append("- `").append(server.getDataSourceName()).append("` : ").append(nullToEmpty(server.getDisplayName())).append("\n"));

        out.append("\n## 알림 공급자 (알림의 dataSourceName)\n\n");
        List<NotificationProvider> providers = notificationProviderRepository.findByApplicationId(applicationId).stream()
                .sorted(Comparator.comparing(NotificationProvider::getDataSourceName)).toList();
        if(providers.isEmpty()) {
            out.append("(없음)\n");
        }
        providers.forEach(provider -> out.append("- `").append(provider.getDataSourceName()).append("` : ").append(nullToEmpty(provider.getDisplayName()))
                .append(" (").append(provider.getType()).append(")\n"));

        out.append("\n## 파일 저장소 (파일 처리의 저장소)\n\n");
        List<DataSourceFileStorage> storages = fileStorageRepository.findByApplicationId(applicationId).stream()
                .sorted(Comparator.comparing(DataSourceFileStorage::getDataSourceName)).toList();
        if(storages.isEmpty()) {
            out.append("(없음)\n");
        }
        storages.forEach(storage -> out.append("- `").append(storage.getDataSourceName()).append("` : ").append(nullToEmpty(storage.getDisplayName()))
                .append(" (").append(storage.getStorageType()).append(")\n"));

        out.append(settingService.get(applicationId).isSchemaEnabled()
                ? "\n데이터베이스의 테이블과 컬럼은 get_table_schema 로 확인한다.\n"
                : "\n이 애플리케이션은 테이블 스키마 조회(get_table_schema)를 끄고 있다. 테이블·컬럼은 사용자에게 확인한다.\n");
        return McpToolResult.text(out.toString());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
