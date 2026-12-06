package com.prometis.appbuilder.app.workflow;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.executor.script.ScriptEngine;
import com.prometis.appbuilder.app.node.*;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.workflow.code.BranchType;
import com.prometis.appbuilder.app.workflow.log.WorkflowExecutionLogService;
import com.prometis.appbuilder.app.workflow.merge.MergeMode;
import com.prometis.appbuilder.app.workflow.merge.MergeMultipleMatches;
import com.prometis.appbuilder.app.workflow.merge.MergeSettings;
import com.prometis.appbuilder.app.workflow.merge.MergeStrategy;
import com.prometis.appbuilder.platform.application.ApplicationGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 병합(MERGE) 노드: 앞 노드들이 메시지 저장소에 담은 두 메시지(Input 1, Input 2)를 결합해 OUT 메시지로 다음 노드에 넘긴다.
 */
class WorkflowMergeNodeTest {
    private static final long WORKFLOW_ID = 1L;
    private static final String APPLICATION_ID = "ehr";
    private static final String WORKFLOW_CODE = "TEST_MERGE";

    private WorkflowRepository workflowRepository;
    private WorkflowNodeRepository workflowNodeRepository;
    private WorkflowEdgeRepository workflowEdgeRepository;
    private WorkflowMergeRepository workflowMergeRepository;
    private NodeExecutorFactory nodeExecutorFactory;
    private NodeExecutor sqlExecutor;
    private final List<List<Map<String, Object>>> lastNodeInput = new ArrayList<>();

    @BeforeEach
    void setUp() {
        workflowRepository = mock(WorkflowRepository.class);
        workflowNodeRepository = mock(WorkflowNodeRepository.class);
        workflowEdgeRepository = mock(WorkflowEdgeRepository.class);
        workflowMergeRepository = mock(WorkflowMergeRepository.class);
        nodeExecutorFactory = mock(NodeExecutorFactory.class);
        sqlExecutor = mock(NodeExecutor.class);

        when(workflowRepository.findByApplicationIdAndWorkflowCode(APPLICATION_ID, WORKFLOW_CODE)).thenReturn(Optional.of(Workflow.builder()
                .applicationId(APPLICATION_ID).id(WORKFLOW_ID).workflowCode(WORKFLOW_CODE).displayName("병합").useAuthValidation(false).build()));

        // SQL 노드: 기능명마다 정해 둔 행을 돌려준다. AFTER 는 받은 행을 그대로 돌려준다(다음 노드에 무엇이 넘어갔는지 본다)
        when(sqlExecutor.execute(any(), anyString(), any(), anyList())).thenAnswer(invocation -> {
            String name = invocation.getArgument(1);
            List<Map<String, Object>> params = invocation.getArgument(3);
            List<Map<String, Object>> results = switch (name) {
                case "EMP" -> List.of(row("empNo", "1001", "name", "홍길동"), row("empNo", "1002", "name", "김철수"), row("empNo", "1003", "name", "이영희"));
                case "DEPT" -> List.of(row("empNo", "1001", "dept", "인사팀"), row("empNo", "1002", "dept", "개발팀"), row("empNo", "1004", "dept", "사업팀"));
                default -> {
                    lastNodeInput.add(params);
                    yield params;
                }
            };
            return NodeResult.builder().resultType(ResultType.SUCCESS).results(new ArrayList<>(results)).build();
        });
        when(nodeExecutorFactory.instance(FunctionType.SQL)).thenReturn(sqlExecutor);
    }

    private WorkflowService service(WorkflowProperties properties) {
        return new WorkflowService(
                workflowRepository,
                workflowNodeRepository,
                workflowEdgeRepository,
                mock(WorkflowConditionRepository.class),
                mock(WorkflowErrorResponseRepository.class),
                nodeExecutorFactory,
                new ConditionEvaluator(new ScriptEngine()),
                mock(WorkflowGuard.class),
                mock(ApplicationGuard.class),
                properties,
                mock(WorkflowExecutionLogService.class),
                workflowMergeRepository
        );
    }

    // n1(SQL EMP -> EMP_LIST) --> n2(SQL DEPT -> DEPT_LIST) --> M(MERGE EMP_LIST + DEPT_LIST -> MERGED) --> n4(SQL MERGED -> AFTER)
    private void flow(MergeSettings settings) {
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                sql("n1", "EMP", "REQ", "EMP_LIST", 1),
                sql("n2", "DEPT", "REQ", "DEPT_LIST", 2),
                merge("M", "EMP_LIST", "MERGED", 3),
                sql("n4", "AFTER", "MERGED", "AFTER", 4)
        ));
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                edge("n1", "n2", 0), edge("n2", "M", 1), edge("M", "n4", 2)
        ));
        when(workflowMergeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(settings == null ? List.of() : List.of(WorkflowMerge.of(WORKFLOW_ID, "M", settings)));
    }

    @Test
    void 두_메시지를_필드로_결합해_다음_노드와_응답에_넘긴다() {
        flow(new MergeSettings("DEPT_LIST", MergeMode.MATCHING_FIELDS, MergeStrategy.KEEP_INPUT1, MergeMultipleMatches.ALL,
                List.of(new MergeSettings.MatchField("empNo", "empNo"))));

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request());

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        List<Map<String, Object>> merged = response.getContents().get("MERGED");
        assertEquals(List.of(
                row("empNo", "1001", "name", "홍길동", "dept", "인사팀"),
                row("empNo", "1002", "name", "김철수", "dept", "개발팀"),
                row("empNo", "1003", "name", "이영희", "dept", null)
        ), merged);
        // 다음 노드는 결합 결과를 IN 으로 받았다
        assertEquals(merged, lastNodeInput.get(0));
        // 입력 메시지는 그대로 남는다
        assertEquals(3, response.getContents().get("EMP_LIST").size());
        assertEquals(3, response.getContents().get("DEPT_LIST").size());
    }

    @Test
    void 위치와_모든조합_방식도_실행된다() {
        flow(new MergeSettings("DEPT_LIST", MergeMode.POSITION, MergeStrategy.KEEP_INPUT2, null, List.of()));
        ResponseMessage position = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request());
        assertEquals(3, position.getContents().get("MERGED").size());
        assertEquals("1004", position.getContents().get("MERGED").get(2).get("input2_empNo"));

        flow(new MergeSettings("DEPT_LIST", MergeMode.ALL_COMBINATIONS, null, null, List.of()));
        ResponseMessage combinations = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request());
        assertEquals(9, combinations.getContents().get("MERGED").size());
    }

    @Test
    void 없는_메시지는_빈_메시지로_본다() {
        flow(new MergeSettings("NOT_PRODUCED", MergeMode.MATCHING_FIELDS, MergeStrategy.ALL_RECORDS, MergeMultipleMatches.ALL,
                List.of(new MergeSettings.MatchField("empNo", "empNo"))));

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request());

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType());
        assertEquals(3, response.getContents().get("MERGED").size());
    }

    @Test
    void 설정이_없으면_에러로_끝난다() {
        flow(null);

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request());

        assertEquals("E-WORKFLOW-019", response.getCode());
        verify(sqlExecutor, never()).execute(any(), eq("AFTER"), any(), anyList());
    }

    @Test
    void 결과가_한도를_넘으면_에러로_끝난다() {
        flow(new MergeSettings("DEPT_LIST", MergeMode.ALL_COMBINATIONS, null, null, List.of()));

        ResponseMessage response = service(new WorkflowProperties(null, null, null, 8)).execute(null, null, APPLICATION_ID, request());

        assertEquals("E-WORKFLOW-020", response.getCode());
    }

    @Test
    void 실행마다_메시지가_섞이지_않는다() {
        flow(new MergeSettings("DEPT_LIST", MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL,
                List.of(new MergeSettings.MatchField("empNo", "empNo"))));
        WorkflowService service = service(WorkflowProperties.defaults());

        ResponseMessage first = service.execute(null, null, APPLICATION_ID, request());
        ResponseMessage second = service.execute(null, null, APPLICATION_ID, request());

        assertEquals(2, first.getContents().get("MERGED").size());
        assertEquals(2, second.getContents().get("MERGED").size());
        assertNotSame(first.getContents().get("MERGED"), second.getContents().get("MERGED"));
    }

    // ================= helpers =================

    private static WorkflowNode sql(String nodeId, String functionName, String inId, String outId, int orderNum) {
        return WorkflowNode.builder().workflowId(WORKFLOW_ID).nodeId(nodeId).functionName(functionName).functionType(FunctionType.SQL)
                .orderNum(orderNum).requestMessageType(MessageType.SELECT).requestMessageId(inId).responseMessageId(outId).build();
    }

    private static WorkflowNode merge(String nodeId, String input1, String outId, int orderNum) {
        return WorkflowNode.builder().workflowId(WORKFLOW_ID).nodeId(nodeId).functionName(nodeId).functionType(FunctionType.MERGE)
                .orderNum(orderNum).requestMessageType(MessageType.SELECT).requestMessageId(input1).responseMessageId(outId).build();
    }

    private static WorkflowEdge edge(String source, String target, int orderNum) {
        return WorkflowEdge.builder().workflowId(WORKFLOW_ID).sourceNodeId(source).targetNodeId(target)
                .branchType(BranchType.DEFAULT).orderNum(orderNum).build();
    }

    private static RequestMessage request() {
        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode(WORKFLOW_CODE);
        RequestMessage request = new RequestMessage();
        request.setHeader(header);
        Map<String, List<Map<String, Object>>> body = new HashMap<>();
        body.put("REQ", new ArrayList<>(List.of(row("q", 1))));
        request.setBody(body);
        return request;
    }

    private static Map<String, Object> row(Object... keyValues) {
        Map<String, Object> row = new LinkedHashMap<>();
        for(int i = 0; i < keyValues.length; i += 2) {
            row.put((String) keyValues[i], keyValues[i + 1]);
        }
        return row;
    }
}
