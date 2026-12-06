package com.prometis.appbuilder.app.datasource;

import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseMeta;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.datasource.filestorage.DataSourceFileStorage;
import com.prometis.appbuilder.app.datasource.filestorage.DataSourceFileStorageRegister;
import com.prometis.appbuilder.app.datasource.notification.DataSourceNotificationRegister;
import com.prometis.appbuilder.app.datasource.notification.NotificationProvider;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServer;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServerRegister;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@EnableConfigurationProperties(DataSourceRefreshProperties.class)
public class DataSourceInitializer {
    @Autowired
    private DataSourceService dataSourceService;
    @Autowired
    private DataSourceRefreshProperties refreshProperties;

    @PostConstruct
    public void loadDataSource() {
        DataSourceRetirer.configure(refreshProperties.retireTimeout());
        DataSourceDatabaseRegister.configure(refreshProperties.warmupTimeout());

        List<DataSourceDatabaseMeta> databases = dataSourceService.getDatabaseMetadata();
        DataSourceDatabaseRegister.initialize(databases);

        List<DataSourceRestServer> restServers = dataSourceService.getDataSourceRestServer();
        DataSourceRestServerRegister.initialize(restServers);

        List<NotificationProvider> notifications = dataSourceService.getNotificationProvider();
        DataSourceNotificationRegister.initialize(notifications);

        List<DataSourceFileStorage> fileStorages = dataSourceService.getDataSourceFileStorage();
        DataSourceFileStorageRegister.initialize(fileStorages);
    }

    // 커넥션 풀은 static 맵에 있어 스프링이 닫아주지 않는다. 서버를 내릴 때(devtools 재시작 포함) 직접 닫는다
    @PreDestroy
    public void closeDataSource() {
        DataSourceDatabaseRegister.closeAll();
        DataSourceRestServerRegister.closeAll();
    }
}
