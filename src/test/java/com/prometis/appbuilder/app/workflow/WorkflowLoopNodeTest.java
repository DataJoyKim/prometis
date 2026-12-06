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
import com.prometis.appbuilder.platform.application.ApplicationGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 반복(LOOP) 노드: IN 메시지의 행마다 반복 흐름(EACH)을 실행하고, 반복 흐름의 결과를 모아 완료 흐름(DEFAULT)으로 이어간다.
 */
class WorkflowLoopNodeTest {
    private static final long WORKFLOW_ID = 1L;
    private static final String APPLICATION_ID = "ehr";
    private static final String WORKFLOW_CODE = "TEST_LOOP";

    private WorkflowRepository workflowRepository;
    private WorkflowNodeRepository workflowNodeRepository;
    private WorkflowEdgeRepository workflowEdgeRepository;
    private WorkflowConditionRepository workflowConditionRepository;
    private WorkflowErrorResponseRepository workflowErrorResponseRepository;
    private NodeExecutorFactory nodeExecutorFactory;
    private NodeExecutor sqlExecutor;

    @BeforeEach
    void setUp() {
        workflowRepository = mock(WorkflowRepository.class);
        workflowNodeRepository = mock(WorkflowNodeRepository.class);
        workflowEdgeRepository = mock(WorkflowEdgeRepository.class);
        workflowConditionRepository = mock(WorkflowConditionRepository.class);
        workflowErrorResponseRepository = mock(WorkflowErrorResponseRepository.class);
        nodeExecutorFactory = mock(NodeExecutorFactory.class);
        sqlExecutor = mock(NodeExecutor.class);

        when(workflowRepository.findByApplicationIdAndWorkflowCode(APPLICATION_ID, WORKFLOW_CODE)).thenReturn(Optional.of(Workflow.builder()
                .applicationId(APPLICATION_ID).id(WORKFLOW_ID).workflowCode(WORKFLOW_CODE).displayName("반복").useAuthValidation(false).build()));

        // SQL 노드: 받은 행마다 {id, node, rows=받은 행 수} 를 돌려준다
        when(sqlExecutor.execute(any(), anyString(), any(), anyList())).thenAnswer(invocation -> {
            List<Map<String, Object>> params = invocation.getArgument(3);
            List<Map<String, Object>> results = new ArrayList<>();
            for(Map<String, Object> param : params) {
                Map<String, Object> row = new HashMap<>();
                row.put("id", param.get("id"));
                row.put("node", invocation.getArgument(1));
                row.put("rows", params.size());
                results.add(row);
            }
            return NodeResult.builder().resultType(ResultType.SUCCESS).results(results).build();
        });
        when(nodeExecutorFactory.instance(FunctionType.SQL)).thenReturn(sqlExecutor);
        when(workflowConditionRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of());
        when(workflowErrorResponseRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of());
    }

    private WorkflowService service(WorkflowProperties properties) {
        return new WorkflowService(
                workflowRepository,
                workflowNodeRepository,
                workflowEdgeRepository,
                workflowConditionRepository,
                workflowErrorResponseRepository,
                nodeExecutorFactory,
                new ConditionEvaluator(new ScriptEngine()),
                mock(WorkflowGuard.class),
                mock(ApplicationGuard.class),
                properties,
                mock(WorkflowExecutionLogService.class),
                mock(WorkflowMergeRepository.class)
        );
    }

    // L1(반복: A 의 행마다, 지금 행 = aItem) --반복--> n2(SQL aItem -> ROW_OUT) --> n3(SQL ROW_OUT -> ROW_OUT2)
    //                                     --완료--> n4(SQL ROW_OUT -> FINAL)
    private void standardFlow() {
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                node("L1", FunctionType.LOOP, "A", "aItem", 1),
                node("n2", FunctionType.SQL, "aItem", "ROW_OUT", 2),
                node("n3", FunctionType.SQL, "ROW_OUT", "ROW_OUT2", 3),
                node("n4", FunctionType.SQL, "ROW_OUT", "FINAL", 4)
        ));
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                edge("L1", "n2", BranchType.EACH, 0),
                edge("n2", "n3", BranchType.DEFAULT, 1),
                edge("L1", "n4", BranchType.DEFAULT, 2)
        ));
    }

    @Test
    void 행마다_반복흐름을_실행하고_결과를_모아_완료흐름으로_넘긴다() {
        standardFlow();

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request(3));

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        // 반복 흐름의 노드는 반복마다 지금 행 하나만 받았다
        verify(sqlExecutor, times(3)).execute(any(), eq("n2"), any(), argThat((List<Map<String, Object>> rows) -> rows.size() == 1));
        verify(sqlExecutor, times(3)).execute(any(), eq("n3"), any(), argThat((List<Map<String, Object>> rows) -> rows.size() == 1));

        // 반복 흐름이 만든 메시지는 모든 반복의 행이 이어 붙는다
        assertEquals(List.of("a1", "a2", "a3"), ids(response, "ROW_OUT"));
        assertEquals(List.of("a1", "a2", "a3"), ids(response, "ROW_OUT2"));
        // 완료 흐름은 모은 결과(3행)를 받았다
        assertEquals(3, response.getContents().get("FINAL").size());
        assertEquals(3, response.getContents().get("FINAL").get(0).get("rows"));
        // 지금 행 메시지(aItem)는 응답에 나오지 않는다
        assertFalse(response.getContents().containsKey("aItem"));
    }

    @Test
    void 마지막_노드를_반복노드로_되돌려_이으면_다음_행으로_넘어간다() {
        // 반복 노드가 첫 노드여도(되돌아오는 연결선 하나뿐) 시작 노드로 잡혀야 한다
        // L1 --반복--> n2 --> n3 --(다음 행)--> L1,  L1 --완료--> n4
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                node("L1", FunctionType.LOOP, "A", "aItem", 1),
                node("n2", FunctionType.SQL, "aItem", "ROW_OUT", 2),
                node("n3", FunctionType.SQL, "ROW_OUT", "ROW_OUT2", 3),
                node("n4", FunctionType.SQL, "ROW_OUT2", "FINAL", 4)
        ));
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                edge("L1", "n2", BranchType.EACH, 0),
                edge("n2", "n3", BranchType.DEFAULT, 1),
                edge("n3", "L1", BranchType.DEFAULT, 2),
                edge("L1", "n4", BranchType.DEFAULT, 3)
        ));

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request(3));

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        verify(sqlExecutor, times(3)).execute(any(), eq("n2"), any(), anyList());
        verify(sqlExecutor, times(3)).execute(any(), eq("n3"), any(), anyList());
        verify(sqlExecutor, times(1)).execute(any(), eq("n4"), any(), anyList());
        assertEquals(List.of("a1", "a2", "a3"), ids(response, "ROW_OUT2"));
        assertEquals(3, response.getContents().get("FINAL").size());
    }

    @Test
    void 앞_노드에서_반복노드로_들어오고_마지막_노드가_되돌아와도_시작은_앞_노드다() {
        // n0 --> L1 --반복--> n2 --(다음 행)--> L1,  L1 --완료--> n4
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                node("L1", FunctionType.LOOP, "A", "aItem", 1),
                node("n0", FunctionType.SQL, "A", "PREPARED", 0),
                node("n2", FunctionType.SQL, "aItem", "ROW_OUT", 2),
                node("n4", FunctionType.SQL, "ROW_OUT", "FINAL", 4)
        ));
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                edge("n0", "L1", BranchType.DEFAULT, 0),
                edge("L1", "n2", BranchType.EACH, 1),
                edge("n2", "L1", BranchType.DEFAULT, 2),
                edge("L1", "n4", BranchType.DEFAULT, 3)
        ));

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request(2));

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        verify(sqlExecutor, times(1)).execute(any(), eq("n0"), any(), anyList());
        verify(sqlExecutor, times(2)).execute(any(), eq("n2"), any(), anyList());
        verify(sqlExecutor, times(1)).execute(any(), eq("n4"), any(), anyList());
    }

    @Test
    void 행이_없으면_반복흐름은_실행하지_않고_완료흐름으로_간다() {
        standardFlow();

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request(0));

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        verify(sqlExecutor, never()).execute(any(), eq("n2"), any(), anyList());
        verify(sqlExecutor).execute(any(), eq("n4"), any(), anyList());
    }

    @Test
    void 반복흐름에서_에러메시지_노드에_닿으면_반복을_멈추고_에러로_끝낸다() {
        // L1 --반복--> c1(조건: id === 'a2') --if--> e1(에러메시지) / --else--> n2(SQL)
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                node("L1", FunctionType.LOOP, "A", "aItem", 1),
                node("c1", FunctionType.CONDITION, "aItem", null, 2),
                node("e1", FunctionType.ERROR_MESSAGE, "aItem", null, 3),
                node("n2", FunctionType.SQL, "aItem", "ROW_OUT", 4)
        ));
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                edge("L1", "c1", BranchType.EACH, 0),
                WorkflowEdge.builder().workflowId(WORKFLOW_ID).sourceNodeId("c1").targetNodeId("e1").branchType(BranchType.CASE).branchId("b1").orderNum(1).build(),
                edge("c1", "n2", BranchType.ELSE, 2)
        ));
        when(workflowConditionRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(WorkflowCondition.builder()
                .workflowId(WORKFLOW_ID).nodeId("c1").branchId("b1").conditionExpression("params[0].id === 'a2'").orderNum(0).build()));
        when(workflowErrorResponseRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(WorkflowErrorResponse.builder()
                .workflowId(WORKFLOW_ID).nodeId("e1").status(422).code("E-LOOP").message("a2 는 안 됩니다").build()));

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request(3));

        assertEquals(422, response.getStatus());
        assertEquals("E-LOOP", response.getCode());
        // 에러를 보낸 지금 행이 IN 메시지로 함께 담긴다
        assertEquals("a2", response.getContents().get("aItem").get(0).get("id"));
        // 첫 번째 행만 처리하고 멈췄다
        verify(sqlExecutor, times(1)).execute(any(), eq("n2"), any(), anyList());
    }

    @Test
    void 반복할_행이_최대_반복수를_넘으면_반복하지_않는다() {
        standardFlow();

        ResponseMessage response = service(new WorkflowProperties(null, null, 2, null)).execute(null, null, APPLICATION_ID, request(3));

        assertEquals(WorkflowErrorMessage.EXCEED_MAX_LOOP_COUNT.getCode(), response.getCode());
        verify(sqlExecutor, never()).execute(any(), anyString(), any(), anyList());
    }

    @Test
    void 반복흐름만_있고_완료_연결이_없으면_반복만_하고_끝난다() {
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(
                node("L1", FunctionType.LOOP, "A", "aItem", 1),
                node("n2", FunctionType.SQL, "aItem", "ROW_OUT", 2)
        ));
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(edge("L1", "n2", BranchType.EACH, 0)));

        ResponseMessage response = service(WorkflowProperties.defaults()).execute(null, null, APPLICATION_ID, request(2));

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        // 반복 흐름 연결선을 완료 흐름으로 잘못 따라가 한 번 더 실행하지 않는다
        verify(sqlExecutor, times(2)).execute(any(), eq("n2"), any(), anyList());
        assertEquals(List.of("a1", "a2"), ids(response, "ROW_OUT"));
    }

    // ---- helpers ----

    private static List<Object> ids(ResponseMessage response, String messageId) {
        return response.getContents().get(messageId).stream().map(row -> row.get("id")).toList();
    }

    private static WorkflowNode node(String nodeId, FunctionType functionType, String inId, String outId, int orderNum) {
        return WorkflowNode.builder()
                .workflowId(WORKFLOW_ID)
                .nodeId(nodeId)
                .functionName(nodeId)
                .functionType(functionType)
                .orderNum(orderNum)
                .requestMessageType(MessageType.SELECT)
                .requestMessageId(inId)
                .responseMessageId(outId)
                .build();
    }

    private static WorkflowEdge edge(String source, String target, BranchType branchType, int orderNum) {
        return WorkflowEdge.builder().workflowId(WORKFLOW_ID).sourceNodeId(source).targetNodeId(target)
                .branchType(branchType).orderNum(orderNum).build();
    }

    private static RequestMessage request(int rowCount) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for(int i = 1; i <= rowCount; i++) {
            rows.add(new HashMap<>(Map.of("id", "a" + i)));
        }
        Map<String, List<Map<String, Object>>> body = new HashMap<>();
        body.put("A", rows);

        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode(WORKFLOW_CODE);
        header.setApplicationId(APPLICATION_ID);

        RequestMessage requestMessage = new RequestMessage();
        requestMessage.setHeader(header);
        requestMessage.setBody(body);
        return requestMessage;
    }
}
