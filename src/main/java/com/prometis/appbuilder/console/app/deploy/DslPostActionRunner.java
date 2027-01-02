package com.prometis.appbuilder.console.app.deploy;

import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.appbuilder.app.datasource.notification.DataSourceNotificationRegister;
import com.prometis.appbuilder.app.datasource.restserver.DataSourceRestServerRegister;
import com.prometis.appbuilder.app.scheduler.SchedulerManagementService;
import com.prometis.appbuilder.app.scheduler.domain.SchedulerJob;
import com.prometis.appbuilder.app.view.ViewSourceStorage;
import com.prometis.appbuilder.console.app.deploy.dsl.DslImporter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * DslImporter 가 DB 에 반영하고 커밋한 뒤에 할 일(HTML 소스, 스케줄러, 데이터소스 연결). 배포와 화면빌더 AI Chat 의 적용이 같이 쓴다.
 */
@Component
@RequiredArgsConstructor
public class DslPostActionRunner {
    private final ViewSourceStorage viewSourceStorage;
    private final SchedulerManagementService schedulerManagementService;

    // DB 커밋 뒤에 할 일. 실패해도 DB 는 되돌리지 않고 경고로 알린다
    public void run(String applicationId, DslImporter.PostActions actions, List<String> warnings) {
        actions.viewSourceWrites().forEach((objectCode, content) -> {
            try {
                viewSourceStorage.write(applicationId, objectCode, content);
            }
            catch (RuntimeException e) {
                warnings.add("화면 '" + objectCode + "' 의 HTML 소스를 쓰지 못했습니다. " + e.getMessage());
            }
        });

        actions.viewSourceDeletes().forEach(objectCode -> {
            try {
                viewSourceStorage.delete(applicationId, objectCode);
            }
            catch (RuntimeException e) {
                warnings.add("지운 화면 '" + objectCode + "' 의 HTML 소스를 지우지 못했습니다. " + e.getMessage());
            }
        });

        for(String jobCode : actions.unscheduleJobCodes()) {
            try {
                schedulerManagementService.unscheduleJob(jobCode);
            }
            catch (Exception e) {
                warnings.add("지운 스케줄러 작업 '" + jobCode + "' 를 내리지 못했습니다. " + e.getMessage());
            }
        }

        for(DslImporter.DataSourceRemoval removal : actions.removedDataSources()) {
            try {
                switch (removal.folder()) {
                    case DATABASE -> DataSourceDatabaseRegister.unregister(applicationId, removal.dataSourceName());
                    case REST_SERVER -> DataSourceRestServerRegister.unregister(applicationId, removal.dataSourceName());
                    case NOTIFICATION_PROVIDER -> DataSourceNotificationRegister.unregister(applicationId, removal.dataSourceName());
                    default -> { }
                }
            }
            catch (RuntimeException e) {
                warnings.add("지운 데이터소스 '" + removal.dataSourceName() + "' 의 연결을 정리하지 못했습니다. " + e.getMessage());
            }
        }

        for(SchedulerJob job : actions.schedulerJobs()) {
            try {
                schedulerManagementService.scheduleOrReplace(job);
            }
            catch (Exception e) {
                warnings.add("스케줄러 작업 '" + job.getJobCode() + "' 를 등록하지 못했습니다. [스케줄러] 화면에서 다시 시작해주세요. " + e.getMessage());
            }
        }
    }
}
