package com.prometis.appbuilder.platform.application;

import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.datasource.filestorage.DataSourceFileStorageRegister;
import com.prometis.appbuilder.app.datasource.notification.DataSourceNotificationRegister;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServerRegister;
import com.prometis.appbuilder.app.plugin.PluginSynchronizer;
import com.prometis.appbuilder.app.scheduler.SchedulerManagementService;
import com.prometis.appbuilder.app.view.ViewSourceStorage;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.function.Consumer;

/**
 * 애플리케이션을 딸린 데이터까지 완전히 지운다. 되돌릴 수 없다.
 * 권한과 삭제 확인은 부르는 쪽(ApplicationManageService, 플랫폼 콘솔)이 한다.
 * DB 행은 한 트랜잭션으로 지우고, 커밋된 뒤 이 서버가 들고 있는 것(스케줄러 작업, 커넥션 풀, 플러그인)과 화면 소스 파일을 정리한다.
 * 애플리케이션이 연결해 쓰던 대상 DB, 파일저장소의 파일, GitHub 저장소는 건드리지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplicationPurgeService {
    private final ApplicationDataCleaner applicationDataCleaner;
    private final EntityManager entityManager;
    private final TransactionTemplate transactionTemplate;
    private final SchedulerManagementService schedulerManagementService;
    private final PluginSynchronizer pluginSynchronizer;
    private final ViewSourceStorage viewSourceStorage;

    private record Resources(List<String> jobCodes, List<String> databases, List<String> restServers,
                             List<String> notifications, List<String> fileStorages, List<String> pluginIds) {
    }

    public void purge(String applicationId) {
        Resources resources = transactionTemplate.execute(status -> {
            Resources found = new Resources(
                    names("SchedulerJob", "jobCode", applicationId),
                    names("DataSourceDatabaseMeta", "dataSourceName", applicationId),
                    names("DataSourceRestServer", "dataSourceName", applicationId),
                    names("NotificationProvider", "dataSourceName", applicationId),
                    names("DataSourceFileStorage", "dataSourceName", applicationId),
                    names("Plugin", "pluginId", applicationId));
            applicationDataCleaner.deleteAll(applicationId);
            return found;
        });

        each("스케줄러 작업", resources.jobCodes(), jobCode -> {
            try {
                schedulerManagementService.unscheduleJob(jobCode);
            }
            catch (org.quartz.SchedulerException e) {
                throw new IllegalStateException(e);
            }
        });
        each("데이터베이스", resources.databases(), name -> DataSourceDatabaseRegister.unregister(applicationId, name));
        each("REST 서버", resources.restServers(), name -> DataSourceRestServerRegister.unregister(applicationId, name));
        each("알림 서버", resources.notifications(), name -> DataSourceNotificationRegister.unregister(applicationId, name));
        each("파일저장소", resources.fileStorages(), name -> DataSourceFileStorageRegister.unregister(applicationId, name));
        each("플러그인", resources.pluginIds(), pluginId -> pluginSynchronizer.remove(applicationId, pluginId));
        each("화면 소스", List.of(applicationId), viewSourceStorage::deleteAll);

        log.info("Application - 애플리케이션 [{}] 을(를) 삭제했습니다.", applicationId);
    }

    private List<String> names(String entity, String field, String applicationId) {
        return entityManager.createQuery("select e." + field + " from " + entity + " e where e.applicationId = :applicationId", String.class)
                .setParameter("applicationId", applicationId)
                .getResultList();
    }

    // DB 는 이미 지워졌으므로 하나가 실패해도 나머지를 계속 정리하고 로그만 남긴다
    private void each(String kind, List<String> names, Consumer<String> action) {
        for(String name : names) {
            try {
                action.accept(name);
            }
            catch (RuntimeException e) {
                log.warn("Application - 삭제한 애플리케이션의 {} [{}] 정리 실패", kind, name, e);
            }
        }
    }
}
