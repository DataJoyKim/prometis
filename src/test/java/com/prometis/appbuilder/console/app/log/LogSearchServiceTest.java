package com.prometis.appbuilder.console.app.log;

import com.prometis.appbuilder.app.view.log.ViewAccessLog;
import com.prometis.appbuilder.app.view.log.ViewAccessLogRepository;
import com.prometis.appbuilder.app.view.log.ViewAccessResult;
import com.prometis.appbuilder.app.workflow.code.WorkflowTrigger;
import com.prometis.appbuilder.app.workflow.log.WorkflowExecutionLog;
import com.prometis.appbuilder.app.workflow.log.NodeExecutionResult;
import com.prometis.appbuilder.app.workflow.log.WorkflowExecutionLogRepository;
import com.prometis.appbuilder.app.workflow.log.WorkflowNodeExecutionLog;
import com.prometis.appbuilder.app.workflow.log.WorkflowNodeExecutionLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 콘솔 Log 화면의 조회 조건(기간, 부분 일치, 사용자, 결과, 실행 경로)과 애플리케이션 분리, 정렬, 페이지를 실제 DB(H2)로 확인한다.
 */
@DataJpaTest
@Import(LogSearchService.class)
class LogSearchServiceTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 20);

    @Autowired
    private LogSearchService logSearchService;
    @Autowired
    private WorkflowExecutionLogRepository workflowExecutionLogRepository;
    @Autowired
    private ViewAccessLogRepository viewAccessLogRepository;
    @Autowired
    private WorkflowNodeExecutionLogRepository workflowNodeExecutionLogRepository;

    private void run(String app, String code, LocalDateTime at, boolean success, WorkflowTrigger trigger, Long userId, String userName) {
        workflowExecutionLogRepository.save(WorkflowExecutionLog.builder()
                .applicationId(app).workflowCode(code).triggerType(trigger)
                .userId(userId).userName(userName)
                .resultType(success ? "SUCCESS" : "ERROR")
                .executedAt(at).executedDate(at.toLocalDate())
                .build());
    }

    private void access(String objectCode, String objectName, String menuCd, String menuNm, LocalDateTime at, ViewAccessResult result) {
        viewAccessLogRepository.save(ViewAccessLog.builder()
                .applicationId("ehr").objectCode(objectCode).objectName(objectName)
                .menuCd(menuCd).menuNm(menuNm)
                .accessResult(result)
                .accessedAt(at).accessedDate(at.toLocalDate())
                .build());
    }

    @Test
    void 워크플로우_로그를_조건으로_찾고_최근_순으로_준다() {
        run("ehr", "getEmployee", DAY.atTime(9, 0), true, WorkflowTrigger.WEB, 1L, "Kim");
        run("ehr", "saveEmployee", DAY.atTime(10, 0), false, WorkflowTrigger.REST_API, 2L, "Lee");
        run("ehr", "getEmployee", DAY.minusDays(5).atTime(9, 0), true, WorkflowTrigger.SCHEDULER, null, null);
        run("other", "getEmployee", DAY.atTime(11, 0), true, WorkflowTrigger.WEB, 1L, "Kim");

        LogSearchService.LogPage<WorkflowExecutionLog> all =
                logSearchService.workflowLogs("ehr", null, null, null, null, null, null, null, null, null);
        assertEquals(3, all.totalElements());
        assertEquals(List.of("saveEmployee", "getEmployee", "getEmployee"),
                all.content().stream().map(WorkflowExecutionLog::getWorkflowCode).toList());

        assertEquals(2, logSearchService.workflowLogs("ehr", DAY, DAY, null, null, null, null, null, null, null).totalElements());
        assertEquals(2, logSearchService.workflowLogs("ehr", null, null, "GETEMP", null, null, null, null, null, null).totalElements());
        assertEquals(1, logSearchService.workflowLogs("ehr", null, null, null, null, "lee", null, null, null, null).totalElements());
        assertEquals(1, logSearchService.workflowLogs("ehr", null, null, null, null, "1", null, null, null, null).totalElements());
        assertEquals(1, logSearchService.workflowLogs("ehr", null, null, null, null, null, "ERROR", null, null, null).totalElements());
        assertEquals(1, logSearchService.workflowLogs("ehr", null, null, null, null, null, null, "SCHEDULER", null, null).totalElements());

        LogSearchService.LogPage<WorkflowExecutionLog> page = logSearchService.workflowLogs("ehr", null, null, null, null, null, null, null, 1, 2);
        assertEquals(3, page.totalElements());
        assertEquals(2, page.totalPages());
        assertEquals(1, page.content().size());
    }

    @Test
    void 화면_로그는_화면과_메뉴를_코드나_이름으로_찾는다() {
        access("emp", "사원 관리", "M01", "인사", DAY.atTime(9, 0), ViewAccessResult.ALLOWED);
        access("dept", "부서 관리", null, null, DAY.atTime(10, 0), ViewAccessResult.FORBIDDEN);

        assertEquals(1, logSearchService.viewLogs("ehr", null, null, "사원", null, null, null, null, null).totalElements());
        assertEquals(1, logSearchService.viewLogs("ehr", null, null, "dept", null, null, null, null, null).totalElements());
        assertEquals(1, logSearchService.viewLogs("ehr", null, null, null, "인사", null, null, null, null).totalElements());
        assertEquals(1, logSearchService.viewLogs("ehr", null, null, null, null, null, "FORBIDDEN", null, null).totalElements());
        // LIKE 특수문자는 글자 그대로 찾는다
        assertEquals(0, logSearchService.viewLogs("ehr", null, null, "%", null, null, null, null, null).totalElements());
    }

    @Test
    void 알_수_없는_조건_값은_거부한다() {
        assertThrows(LogSearchService.LogSearchException.class,
                () -> logSearchService.viewLogs("ehr", null, null, null, null, null, "NOPE", null, null));
        assertThrows(LogSearchService.LogSearchException.class,
                () -> logSearchService.workflowLogs("ehr", null, null, null, null, null, null, "NOPE", null, null));
    }

    @Test
    void 빌더_실행기록은_코드가_같은_워크플로우만_주고_실행_하나의_노드로그를_순서대로_준다() {
        run("ehr", "getEmployee", DAY.atTime(9, 0), true, WorkflowTrigger.WEB, 1L, "Kim");
        run("ehr", "getEmployeeList", DAY.atTime(9, 5), true, WorkflowTrigger.WEB, 1L, "Kim");
        workflowExecutionLogRepository.save(WorkflowExecutionLog.builder()
                .applicationId("ehr").executionId("exec-1").workflowCode("getEmployee").resultType("ERROR")
                .executedAt(DAY.atTime(10, 0)).executedDate(DAY).build());
        node("ehr", "exec-1", 2, NodeExecutionResult.FAILURE, "[{\"id\":1}]", "boom");
        node("ehr", "exec-1", 1, NodeExecutionResult.SUCCESS, "[]", null);
        node("other", "exec-1", 1, NodeExecutionResult.SUCCESS, "[]", null);

        assertEquals(2, logSearchService.workflowExecutions("ehr", "getEmployee", null, null).totalElements());
        assertEquals(0, logSearchService.workflowExecutions("other", "getEmployee", null, null).totalElements());

        LogSearchService.ExecutionDetail detail = logSearchService.execution("ehr", "exec-1");
        assertEquals("ERROR", detail.execution().getResultType());
        assertEquals(List.of(1, 2), detail.nodes().stream().map(WorkflowNodeExecutionLog::getSeq).toList());
        assertEquals("boom", detail.nodes().get(1).getErrorMessage());
        assertEquals("[{\"id\":1}]", detail.nodes().get(1).getRequestData());

        // 다른 애플리케이션의 실행은 보이지 않는다
        assertNull(logSearchService.execution("ehr2", "exec-1").execution());
        assertTrue(logSearchService.execution("ehr2", "exec-1").nodes().isEmpty());
    }

    private void node(String app, String executionId, int seq, NodeExecutionResult result, String request, String error) {
        workflowNodeExecutionLogRepository.save(WorkflowNodeExecutionLog.builder()
                .applicationId(app).executionId(executionId).seq(seq).workflowCode("getEmployee").depth(1)
                .nodeId("n" + seq).functionType("SQL").functionName("Q" + seq).resultType(result)
                .requestData(request).errorMessage(error)
                .startedAt(DAY.atTime(10, 0)).executedDate(DAY).build());
    }
}
