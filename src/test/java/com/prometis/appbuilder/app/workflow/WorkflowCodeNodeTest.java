package com.prometis.appbuilder.app.workflow;

import com.prometis.appbuilder.app.code.CodeFunction;
import com.prometis.appbuilder.app.code.CodeFunctionRepository;
import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.executor.script.ScriptEngine;
import com.prometis.appbuilder.app.node.*;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.node.executor.CodeExecutor;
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
 * 코드(CODE) 노드: 노드에 적은 스크립트를 실제 스크립트 엔진으로 실행하고, IN/OUT 메시지 유형대로 주고받는지 확인한다.
 */
class WorkflowCodeNodeTest {
    private static final long WORKFLOW_ID = 1L;
    private static final String APPLICATION_ID = "ehr";
    private static final String WORKFLOW_CODE = "TEST_CODE_NODE";

    private WorkflowNodeRepository workflowNodeRepository;
    private WorkflowEdgeRepository workflowEdgeRepository;
    private WorkflowService workflowService;
    private CodeExecutor codeExecutor;
    // 등록된 코드 {codeName: script}
    private final Map<String, String> codes = new HashMap<>();

    @BeforeEach
    void setUp() {
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        workflowNodeRepository = mock(WorkflowNodeRepository.class);
        workflowEdgeRepository = mock(WorkflowEdgeRepository.class);
        WorkflowConditionRepository workflowConditionRepository = mock(WorkflowConditionRepository.class);
        WorkflowErrorResponseRepository workflowErrorResponseRepository = mock(WorkflowErrorResponseRepository.class);
        NodeExecutorFactory nodeExecutorFactory = mock(NodeExecutorFactory.class);
        NodeExecutor sqlExecutor = mock(NodeExecutor.class);
        // 코드 노드는 기능명(여기서는 노드ID)으로 등록된 코드(CodeFunction)를 찾는다
        CodeFunctionRepository codeFunctionRepository = mock(CodeFunctionRepository.class);
        when(codeFunctionRepository.findByApplicationIdAndCodeName(eq(APPLICATION_ID), anyString())).thenAnswer(invocation -> {
            String codeName = invocation.getArgument(1);
            return Optional.ofNullable(codes.get(codeName)).map(script -> CodeFunction.builder()
                    .applicationId(APPLICATION_ID).codeName(codeName).displayName(codeName).script(script).build());
        });
        codeExecutor = new CodeExecutor(new ScriptEngine(), new NodeConfig(), codeFunctionRepository);

        when(workflowRepository.findByApplicationIdAndWorkflowCode(APPLICATION_ID, WORKFLOW_CODE)).thenReturn(Optional.of(Workflow.builder()
                .applicationId(APPLICATION_ID).id(WORKFLOW_ID).workflowCode(WORKFLOW_CODE).displayName("코드 노드").useAuthValidation(false).build()));

        // SQL 노드는 받은 행 수를 돌려준다
        when(sqlExecutor.execute(any(), anyString(), any(), anyList())).thenAnswer(invocation -> NodeResult.builder()
                .resultType(ResultType.SUCCESS)
                .results(List.of(new HashMap<>(Map.of("rows", ((List<?>) invocation.getArgument(3)).size()))))
                .build());
        when(nodeExecutorFactory.instance(FunctionType.SQL)).thenReturn(sqlExecutor);
        when(nodeExecutorFactory.instance(FunctionType.CODE)).thenReturn(codeExecutor);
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
    void 메시지선택_IN의_행을_가공해서_OUT_메시지에_담고_다음_노드가_이어서_쓴다() {
        flow(
                code("n1", "return params.map(function (row) { return { id: row.id, upper: row.id.toUpperCase() }; });",
                        MessageType.SELECT, "A", MessageType.SELECT, "A_UPPER"),
                node("n2", FunctionType.SQL, "Q1", MessageType.SELECT, "A_UPPER", MessageType.SELECT, "OUT_SQL")
        );

        ResponseMessage response = execute();

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        List<Map<String, Object>> rows = response.getContents().get("A_UPPER");
        assertEquals(2, rows.size());
        assertEquals("A1", rows.get(0).get("upper"));
        assertEquals(2, response.getContents().get("OUT_SQL").get(0).get("rows"));
    }

    @Test
    void 모든메시지_IN_OUT은_저장소_전체를_받고_돌려준_키마다_담는다() {
        flow(code("n1", "return { TOTAL: { n: params.A.length + params.B.length }, COPY: params.B };",
                MessageType.ALL, null, MessageType.ALL, null));

        ResponseMessage response = execute();

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        assertEquals(3, ((Number) response.getContents().get("TOTAL").get(0).get("n")).intValue());
        assertEquals("b1", response.getContents().get("COPY").get(0).get("id"));
    }

    @Test
    void 스크립트_에러나_빈_스크립트는_실패한_노드가_된다() {
        flow(code("n1", "throw new Error('boom');", MessageType.SELECT, "A", MessageType.SELECT, "X"));
        assertNotEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, execute().getResultType());

        flow(code("n1", "  ", MessageType.SELECT, "A", MessageType.SELECT, "X"));
        assertNotEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, execute().getResultType());
    }

    @Test
    void 등록되지_않은_코드를_가리키면_이유와_함께_실패한다() {
        flow(node("n1", FunctionType.CODE, "NO_SUCH_CODE", MessageType.SELECT, "A", MessageType.SELECT, "X"));

        assertNotEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, execute().getResultType());

        NodeResult result = codeExecutor.execute(null, "NO_SUCH_CODE", header(), List.of());
        assertEquals(ResultType.FAILURE, result.getResultType());
        assertTrue(result.getMessage().contains("NO_SUCH_CODE"), result.getMessage());
    }

    @Test
    void 같은_코드를_여러_노드가_기능명으로_다시_쓴다() {
        codes.put("DOUBLE", "return params.map(function (r) { return { v: r.v * 2 }; });");
        flow(
                node("n1", FunctionType.CODE, "DOUBLE", MessageType.SELECT, "N", MessageType.SELECT, "N2"),
                node("n2", FunctionType.CODE, "DOUBLE", MessageType.SELECT, "N2", MessageType.SELECT, "N4")
        );

        ResponseMessage response = execute();

        assertEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), response.getMessage());
        assertEquals(12, ((Number) response.getContents().get("N4").get(0).get("v")).intValue());
    }

    @Test
    void 테스트_실행은_돌려준_값과_에러를_그대로_준다() {
        CodeExecutor.CodeRunResult ok = codeExecutor.run("return params.length;", List.of(Map.of("a", 1), Map.of("a", 2)));
        assertTrue(ok.success());
        assertEquals(2, ((Number) ok.result()).intValue());

        CodeExecutor.CodeRunResult failed = codeExecutor.run("return notDefined.x;", List.of());
        assertFalse(failed.success());
        assertNotNull(failed.error());
    }

    // ---- helpers ----

    private void flow(WorkflowNode... nodes) {
        when(workflowNodeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(List.of(nodes));
        List<WorkflowEdge> edges = new ArrayList<>();
        for(int i = 0; i + 1 < nodes.length; i++) {
            edges.add(WorkflowEdge.builder().workflowId(WORKFLOW_ID).sourceNodeId(nodes[i].getNodeId()).targetNodeId(nodes[i + 1].getNodeId())
                    .branchType(BranchType.DEFAULT).orderNum(i).build());
        }
        when(workflowEdgeRepository.findByWorkflowId(WORKFLOW_ID)).thenReturn(edges);
    }

    // 노드ID 와 같은 코드명으로 코드를 등록하고, 그 코드를 가리키는 코드 노드를 만든다
    private WorkflowNode code(String nodeId, String script, MessageType inType, String inId, MessageType outType, String outId) {
        codes.put(nodeId, script);
        return node(nodeId, FunctionType.CODE, nodeId, inType, inId, outType, outId);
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

    private static RequestMessage.Header header() {
        RequestMessage.Header header = new RequestMessage.Header();
        header.setApplicationId(APPLICATION_ID);
        return header;
    }

    private ResponseMessage execute() {
        Map<String, List<Map<String, Object>>> body = new HashMap<>();
        body.put("A", new ArrayList<>(List.of(new HashMap<>(Map.of("id", "a1")), new HashMap<>(Map.of("id", "a2")))));
        body.put("B", new ArrayList<>(List.of(new HashMap<>(Map.of("id", "b1")))));
        body.put("N", new ArrayList<>(List.of(new HashMap<>(Map.of("v", 3)))));

        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode(WORKFLOW_CODE);
        header.setApplicationId(APPLICATION_ID);

        RequestMessage requestMessage = new RequestMessage();
        requestMessage.setHeader(header);
        requestMessage.setBody(body);

        return workflowService.execute(null, null, APPLICATION_ID, requestMessage);
    }
}
