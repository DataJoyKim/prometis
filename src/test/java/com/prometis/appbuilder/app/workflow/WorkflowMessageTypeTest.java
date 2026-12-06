package com.prometis.appbuilder.app.workflow;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.executor.script.ScriptEngine;
import com.prometis.appbuilder.app.message.MessageProcessor;
import com.prometis.appbuilder.app.message.MessageProcessorRepository;
import com.prometis.appbuilder.app.message.MessageProcessorService;
import com.prometis.appbuilder.app.node.*;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.NodeMessagePolicy;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.node.executor.MessageProcessorExecutor;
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
 * 노드 IN/OUT 메시지 유형(메시지없음 / 메시지선택 / 모든메시지)에 따라 노드에 넘기는 값과 저장소에 담기는 값이 달라지는지 확인한다.
 * 메시지 처리 노드는 실제 스크립트 엔진으로 실행한다.
 */
class WorkflowMessageTypeTest {
    private static final long WORKFLOW_ID = 1L;
    private static final String APPLICATION_ID = "ehr";
    private static final String WORKFLOW_CODE = "TEST_MESSAGE_TYPE";

    private WorkflowNodeRepository workflowNodeRepository;
    private WorkflowEdgeRepository workflowEdgeRepository;
    private WorkflowErrorResponseRepository workflowErrorResponseRepository;
    private MessageProcessorRepository messageProcessorRepository;
    private NodeExecutor sqlExecutor;
    private WorkflowService workflowService;

    @BeforeEach
    void setUp() {
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        workflowNodeRepository = mock(WorkflowNodeRepository.class);
        workflowEdgeRepository = mock(WorkflowEdgeRepository.class);
        WorkflowConditionRepository workflowConditionRepository = mock(WorkflowConditionRepository.class);
        workflowErrorResponseRepository = mock(WorkflowErrorResponseRepository.class);
        messageProcessorRepository = mock(MessageProcessorRepository.class);
        NodeExecutorFactory nodeExecutorFactory = mock(NodeExecutorFactory.class);
        sqlExecutor = mock(NodeExecutor.class);

        when(workflowRepository.findByApplicationIdAndWorkflowCode(APPLICATION_ID, WORKFLOW_CODE)).thenReturn(Optional.of(Workflow.builder()
                .applicationId(APPLICATION_ID).id(WORKFLOW_ID).workflowCode(WORKFLOW_CODE).displayName("메시지 유형").useAuthValidation(false).build()));

        // SQL 노드는 받은 행 수를 돌려준다
        when(sqlExecutor.execute(any(), anyString(), any(), anyList())).thenAnswer(invocation -> NodeResult.builder()
                .resultType(ResultType.SUCCESS)
                .results(List.of(new HashMap<>(Map.of("rows", ((List<?>) invocation.getArgument(3)).size()))))
                .build());
        when(nodeExecutorFactory.instance(FunctionType.SQL)).thenReturn(sqlExecutor);
        when(nodeExecutorFactory.instance(FunctionType.MESSAGE_PROCESSOR)).thenReturn(new MessageProcessorExecutor(
                new MessageProcessorService(messageProcessorRepository, new ScriptEngine()), new NodeConfig()));
        when(workflowConditionRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of());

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
                mock(WorkflowExecutionLogService.class),
                mock(WorkflowMergeRepository.class)
        );
    }

    @Test
    void 모든메시지_IN은_저장소_전체를_넘기고_OUT은_돌려준_키마다_담는다() {
        processor("P_ALL", "return { SUM: [{ total: params.A.length + params.B.length }], FIRST: params.A[0] };");
        // 메시지없음 IN 이면 params 는 빈 배열이다
        processor("P_COUNT", "return [{ n: params.length }];");
        // 메시지없음 OUT 이면 돌려준 값은 어디에도 담기지 않는다
        processor("P_DROP", "return [{ dropped: true }];");

        flow(
                node("n1", FunctionType.MESSAGE_PROCESSOR, "P_ALL", MessageType.ALL, null, MessageType.ALL, null),
                node("n2", FunctionType.SQL, "Q1", MessageType.SELECT, "SUM", MessageType.SELECT, "OUT_SQL"),
                node("n3", FunctionType.MESSAGE_PROCESSOR, "P_COUNT", MessageType.NONE, null, MessageType.SELECT, "CNT"),
                node("n4", FunctionType.MESSAGE_PROCESSOR, "P_DROP", MessageType.SELECT, "A", MessageType.NONE, null)
        );

        ResponseMessage response = execute();

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        assertEquals(Set.of("SUM", "FIRST", "OUT_SQL", "CNT"), response.getContents().keySet());
        assertEquals(3, ((Number) response.getContents().get("SUM").get(0).get("total")).intValue());
        assertEquals("a1", response.getContents().get("FIRST").get(0).get("id"));
        // SQL 노드는 메시지선택한 SUM 의 행 1개를 받았다
        assertEquals(1, response.getContents().get("OUT_SQL").get(0).get("rows"));
        assertEquals(0, ((Number) response.getContents().get("CNT").get(0).get("n")).intValue());
    }

    @Test
    void 모든메시지_OUT인데_객체가_아닌_값을_돌려주면_실패한다() {
        processor("P_BAD", "return [{ x: 1 }];");
        flow(node("n1", FunctionType.MESSAGE_PROCESSOR, "P_BAD", MessageType.SELECT, "A", MessageType.ALL, null));

        ResponseMessage response = execute();

        assertNotEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType());
    }

    @Test
    void 에러메시지_노드는_IN_메시지를_contents_보다_앞에_담는다() {
        flow(node("e1", FunctionType.ERROR_MESSAGE, "e1", MessageType.SELECT, "A", MessageType.NONE, null));
        when(workflowErrorResponseRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(WorkflowErrorResponse.builder()
                .workflowId(WORKFLOW_ID).nodeId("e1").status(400).code("E-1").message("오류").contents("B, A").build()));

        ResponseMessage response = execute();

        assertEquals(List.of("A", "B"), new ArrayList<>(response.getContents().keySet()));
    }

    @Test
    void 노드_종류마다_쓸_수_있는_유형만_허용하고_저장값이_없으면_기본값이다() {
        assertEquals(List.of(MessageType.SELECT), NodeMessagePolicy.allowedIn(FunctionType.SQL));
        assertEquals(List.of(MessageType.SELECT), NodeMessagePolicy.allowedOut(FunctionType.REST_CLIENT));
        assertEquals(List.of(MessageType.NONE), NodeMessagePolicy.allowedOut(FunctionType.CONDITION));
        assertEquals(List.of(MessageType.NONE), NodeMessagePolicy.allowedOut(FunctionType.ERROR_MESSAGE));
        assertEquals(Set.of(MessageType.NONE, MessageType.SELECT, MessageType.ALL), new HashSet<>(NodeMessagePolicy.allowedIn(FunctionType.MESSAGE_PROCESSOR)));
        assertEquals(List.of(MessageType.ALL), NodeMessagePolicy.allowedIn(FunctionType.WORKFLOW));

        // 쓸 수 없는 값이나 빈 값은 기본값으로 실행한다
        assertEquals(MessageType.SELECT, NodeMessagePolicy.resolveIn(FunctionType.SQL, MessageType.ALL));
        assertEquals(MessageType.SELECT, NodeMessagePolicy.resolveIn(FunctionType.MESSAGE_PROCESSOR, null));
        assertEquals(MessageType.NONE, NodeMessagePolicy.resolveOut(FunctionType.CONDITION, null));
        assertThrows(IllegalArgumentException.class, () -> MessageType.of("EVERYTHING"));
    }

    // ---- helpers ----

    private void processor(String name, String script) {
        when(messageProcessorRepository.findByApplicationIdAndProcessorName(APPLICATION_ID, name))
                .thenReturn(Optional.of(MessageProcessor.builder().applicationId(APPLICATION_ID).processorName(name).displayName(name).script(script).build()));
    }

    // 주어진 노드를 차례로 잇는다
    private void flow(WorkflowNode... nodes) {
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(nodes));
        List<WorkflowEdge> edges = new ArrayList<>();
        for(int i = 0; i + 1 < nodes.length; i++) {
            edges.add(WorkflowEdge.builder().workflowId(WORKFLOW_ID).sourceNodeId(nodes[i].getNodeId()).targetNodeId(nodes[i + 1].getNodeId())
                    .branchType(BranchType.DEFAULT).orderNum(i).build());
        }
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(edges);
    }

    private static WorkflowNode node(String nodeId, FunctionType functionType, String functionName,
                                     MessageType inType, String inId, MessageType outType, String outId) {
        return WorkflowNode.builder()
                .workflowId(WORKFLOW_ID)
                .nodeId(nodeId)
                .functionName(functionName)
                .functionType(functionType)
                .orderNum(Integer.parseInt(nodeId.substring(1)))
                .requestMessageType(inType)
                .requestMessageId(inId)
                .responseMessageType(outType)
                .responseMessageId(outId)
                .build();
    }

    private ResponseMessage execute() {
        Map<String, List<Map<String, Object>>> body = new HashMap<>();
        body.put("A", new ArrayList<>(List.of(new HashMap<>(Map.of("id", "a1")), new HashMap<>(Map.of("id", "a2")))));
        body.put("B", new ArrayList<>(List.of(new HashMap<>(Map.of("id", "b1")))));

        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode(WORKFLOW_CODE);
        header.setApplicationId(APPLICATION_ID);

        RequestMessage requestMessage = new RequestMessage();
        requestMessage.setHeader(header);
        requestMessage.setBody(body);

        return workflowService.execute(null, null, APPLICATION_ID, requestMessage);
    }
}
