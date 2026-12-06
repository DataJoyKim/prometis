package com.prometis.appbuilder.app.workflow;

import com.prometis.appbuilder.app.code.CodeFunction;
import com.prometis.appbuilder.app.code.CodeFunctionRepository;
import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.executor.script.ScriptEngine;
import com.prometis.appbuilder.app.node.*;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.executor.CodeExecutor;
import com.prometis.appbuilder.app.workflow.code.BranchType;
import com.prometis.appbuilder.app.workflow.log.NodeExecutionResult;
import com.prometis.appbuilder.app.workflow.log.NodeExecutionTrace;
import com.prometis.appbuilder.app.workflow.log.WorkflowExecutionLogService;
import com.prometis.appbuilder.platform.application.ApplicationGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 노드 실행 로그: 노드마다 요청 파라미터 / 결과 / 응답 또는 실패 메시지가 실행 순서대로 남고, 실행 로그와 같은 executionId 로 저장되는지 본다.
 */
class WorkflowNodeExecutionLogTest {
    private static final long WORKFLOW_ID = 1L;
    private static final String APPLICATION_ID = "ehr";
    private static final String WORKFLOW_CODE = "TEST_NODE_LOG";

    private WorkflowNodeRepository workflowNodeRepository;
    private WorkflowEdgeRepository workflowEdgeRepository;
    private WorkflowConditionRepository workflowConditionRepository;
    private NodeExecutor sqlExecutor;
    private WorkflowExecutionLogService logService;
    private WorkflowService workflowService;
    // 등록된 코드 {codeName: script}
    private final Map<String, String> codes = new HashMap<>();

    @BeforeEach
    void setUp() {
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        workflowNodeRepository = mock(WorkflowNodeRepository.class);
        workflowEdgeRepository = mock(WorkflowEdgeRepository.class);
        workflowConditionRepository = mock(WorkflowConditionRepository.class);
        WorkflowErrorResponseRepository workflowErrorResponseRepository = mock(WorkflowErrorResponseRepository.class);
        NodeExecutorFactory nodeExecutorFactory = mock(NodeExecutorFactory.class);
        sqlExecutor = mock(NodeExecutor.class);
        logService = mock(WorkflowExecutionLogService.class);

        when(workflowRepository.findByApplicationIdAndWorkflowCode(APPLICATION_ID, WORKFLOW_CODE)).thenReturn(Optional.of(Workflow.builder()
                .applicationId(APPLICATION_ID).id(WORKFLOW_ID).workflowCode(WORKFLOW_CODE).displayName("노드 로그").useAuthValidation(false).build()));
        when(nodeExecutorFactory.instance(FunctionType.SQL)).thenReturn(sqlExecutor);
        // 코드 노드는 기능명(여기서는 노드ID)으로 등록된 코드(CodeFunction)를 찾는다
        CodeFunctionRepository codeFunctionRepository = mock(CodeFunctionRepository.class);
        when(codeFunctionRepository.findByApplicationIdAndCodeName(eq(APPLICATION_ID), anyString())).thenAnswer(invocation -> {
            String codeName = invocation.getArgument(1);
            return Optional.ofNullable(codes.get(codeName)).map(script -> CodeFunction.builder()
                    .applicationId(APPLICATION_ID).codeName(codeName).displayName(codeName).script(script).build());
        });
        when(nodeExecutorFactory.instance(FunctionType.CODE)).thenReturn(new CodeExecutor(new ScriptEngine(), new NodeConfig(), codeFunctionRepository));
        when(workflowConditionRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of());
        when(workflowErrorResponseRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of());
        when(logService.startTrace(anyString())).thenAnswer(invocation -> new NodeExecutionTrace(invocation.getArgument(0), 100_000, 500));

        workflowService = new WorkflowService(
                workflowRepository,
                workflowNodeRepository,
                workflowEdgeRepository,
                workflowConditionRepository,
                workflowErrorResponseRepository,
                nodeExecutorFactory,
                new ConditionEvaluator(new ScriptEngine()),
                mock(WorkflowGuard.class),
                mock(ApplicationGuard.class),
                WorkflowProperties.defaults(),
                logService,
                mock(WorkflowMergeRepository.class)
        );
    }

    @Test
    void 노드마다_요청_응답_실패메시지와_조건분기의_가지가_실행순서대로_남는다() {
        // n1(코드: A -> A2) -> c1(조건: A2 가 5행 넘으면 n9, 아니면 else -> n3) -> n3(코드: 에러)
        nodes(
                code("n1", "return params.map(function (r) { return { id: r.id + '!' }; });", "A", "A2"),
                WorkflowNode.builder().workflowId(WORKFLOW_ID).nodeId("c1").functionName("c1").functionType(FunctionType.CONDITION)
                        .orderNum(2).requestMessageType(MessageType.SELECT).requestMessageId("A2").build(),
                code("n3", "throw new Error('잘못된 값');", "A2", "A3"),
                code("n9", "return [];", "A2", "A9")
        );
        when(workflowConditionRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(WorkflowCondition.builder()
                .workflowId(WORKFLOW_ID).nodeId("c1").branchId("b1").conditionExpression("params.length > 5").orderNum(0).build()));
        edges(edge("n1", "c1", BranchType.DEFAULT, null), edge("c1", "n9", BranchType.CASE, "b1"), edge("c1", "n3", BranchType.ELSE, null));

        MockHttpServletResponse httpResponse = new MockHttpServletResponse();
        ResponseMessage response = execute(httpResponse);
        assertNotEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType());

        Recorded recorded = recorded();
        assertEquals(httpResponse.getHeader(WorkflowService.EXECUTION_ID_HEADER), recorded.executionId);
        List<NodeExecutionTrace.Entry> entries = recorded.trace.getEntries();
        assertEquals(List.of("n1", "c1", "n3"), entries.stream().map(NodeExecutionTrace.Entry::getNodeId).toList());

        NodeExecutionTrace.Entry n1 = entries.get(0);
        assertEquals(NodeExecutionResult.SUCCESS, n1.getResultType());
        assertTrue(n1.getRequestData().contains("\"a1\""), n1.getRequestData());
        assertTrue(n1.getResponseData().contains("a1!"), n1.getResponseData());

        NodeExecutionTrace.Entry c1 = entries.get(1);
        assertTrue(c1.getResponseData().contains("\"else\""), c1.getResponseData());
        assertTrue(c1.getResponseData().contains("\"n3\""), c1.getResponseData());

        NodeExecutionTrace.Entry n3 = entries.get(2);
        assertEquals(NodeExecutionResult.FAILURE, n3.getResultType());
        assertTrue(n3.getErrorMessage().contains("잘못된 값"), n3.getErrorMessage());
    }

    @Test
    void 반복_흐름의_노드는_행마다_몇_번째_행인지와_함께_남는다() {
        nodes(
                WorkflowNode.builder().workflowId(WORKFLOW_ID).nodeId("L1").functionName("L1").functionType(FunctionType.LOOP).orderNum(1)
                        .requestMessageType(MessageType.SELECT).requestMessageId("A")
                        .responseMessageType(MessageType.SELECT).responseMessageId("aItem").build(),
                code("n2", "return params;", "aItem", "OUT")
        );
        edges(edge("L1", "n2", BranchType.EACH, null), edge("n2", "L1", BranchType.DEFAULT, null));

        execute(null);

        List<NodeExecutionTrace.Entry> entries = recorded().trace.getEntries();
        // 반복 노드가 먼저 시작되고, 몸통 노드가 행마다 남는다
        assertEquals(List.of("L1", "n2", "n2"), entries.stream().map(NodeExecutionTrace.Entry::getNodeId).toList());
        assertNull(entries.get(0).getLoopPath());
        assertEquals("1", entries.get(1).getLoopPath());
        assertEquals("2", entries.get(2).getLoopPath());
        assertEquals(NodeExecutionResult.SUCCESS, entries.get(0).getResultType());
        assertTrue(entries.get(0).getResponseData().contains("\"rows\":2"), entries.get(0).getResponseData());
    }

    @Test
    void 노드에서_예외가_나면_그_노드를_실패로_남기고_실행_로그도_남긴다() {
        nodes(WorkflowNode.builder().workflowId(WORKFLOW_ID).nodeId("n1").functionName("Q1").functionType(FunctionType.SQL).orderNum(1)
                .requestMessageType(MessageType.SELECT).requestMessageId("A")
                .responseMessageType(MessageType.SELECT).responseMessageId("OUT").build());
        edges();
        when(sqlExecutor.execute(any(), anyString(), any(), anyList())).thenThrow(new IllegalStateException("DB 연결 끊김"));

        assertThrows(IllegalStateException.class, () -> execute(null));

        NodeExecutionTrace.Entry n1 = recorded().trace.getEntries().get(0);
        assertEquals(NodeExecutionResult.FAILURE, n1.getResultType());
        assertTrue(n1.getErrorMessage().contains("DB 연결 끊김"), n1.getErrorMessage());
    }

    @Test
    void 남길_수_있는_노드_수를_넘으면_남기지_않고_개수만_센다() {
        when(logService.startTrace(anyString())).thenAnswer(invocation -> new NodeExecutionTrace(invocation.getArgument(0), 10, 1));
        nodes(code("n1", "return params;", "A", "B"), code("n2", "return params;", "B", "C"));
        edges(edge("n1", "n2", BranchType.DEFAULT, null));

        execute(null);

        NodeExecutionTrace trace = recorded().trace;
        assertEquals(1, trace.getEntries().size());
        assertEquals(1, trace.getDropped());
        // 요청 JSON 은 10글자에서 잘린다
        assertEquals(10, trace.getEntries().get(0).getRequestData().length());
    }

    // ---- helpers ----

    private record Recorded(String executionId, NodeExecutionTrace trace) {
    }

    private Recorded recorded() {
        ArgumentCaptor<String> executionId = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<NodeExecutionTrace> trace = ArgumentCaptor.forClass(NodeExecutionTrace.class);
        verify(logService).record(any(), eq(APPLICATION_ID), any(), any(), any(), any(), anyLong(), executionId.capture(), trace.capture());
        return new Recorded(executionId.getValue(), trace.getValue());
    }

    private void nodes(WorkflowNode... nodes) {
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(nodes));
    }

    private void edges(WorkflowEdge... edges) {
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(edges));
    }

    private static WorkflowEdge edge(String source, String target, BranchType type, String branchId) {
        return WorkflowEdge.builder().workflowId(WORKFLOW_ID).sourceNodeId(source).targetNodeId(target).branchType(type).branchId(branchId).orderNum(0).build();
    }

    // 노드ID 와 같은 코드명으로 코드를 등록하고, 그 코드를 가리키는 코드 노드를 만든다
    private WorkflowNode code(String nodeId, String script, String inId, String outId) {
        codes.put(nodeId, script);
        return WorkflowNode.builder()
                .workflowId(WORKFLOW_ID)
                .nodeId(nodeId)
                .functionName(nodeId)
                .functionType(FunctionType.CODE)
                .orderNum(Integer.parseInt(nodeId.substring(1)))
                .requestMessageType(MessageType.SELECT)
                .requestMessageId(inId)
                .responseMessageType(MessageType.SELECT)
                .responseMessageId(outId)
                .build();
    }

    private ResponseMessage execute(MockHttpServletResponse httpResponse) {
        Map<String, List<Map<String, Object>>> body = new HashMap<>();
        body.put("A", new ArrayList<>(List.of(new HashMap<>(Map.of("id", "a1")), new HashMap<>(Map.of("id", "a2")))));

        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode(WORKFLOW_CODE);

        RequestMessage requestMessage = new RequestMessage();
        requestMessage.setHeader(header);
        requestMessage.setBody(body);

        return workflowService.execute(null, httpResponse, APPLICATION_ID, requestMessage);
    }
}
