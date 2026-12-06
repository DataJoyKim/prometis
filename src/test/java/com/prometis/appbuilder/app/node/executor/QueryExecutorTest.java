package com.prometis.appbuilder.app.node.executor;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.executor.script.ScriptEngine;
import com.prometis.appbuilder.app.node.*;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.query.QueryRequest;
import com.prometis.appbuilder.app.query.QueryResult;
import com.prometis.appbuilder.app.query.QueryService;
import com.prometis.appbuilder.app.query.code.QueryResultCode;
import com.prometis.appbuilder.app.workflow.*;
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
 * SQL 노드: IN 행마다 쿼리를 실행하고, SQL 이 실패하면 노드를 실패로 돌려준다
 * (예전에는 실패 결과 [{errorCode, message}] 가 성공한 노드의 OUT 행으로 다음 노드에 흘러갔다).
 */
class QueryExecutorTest {
    private QueryService queryService;
    private QueryExecutor queryExecutor;

    @BeforeEach
    void setUp() {
        queryService = mock(QueryService.class);
        queryExecutor = new QueryExecutor(queryService, new NodeConfig());

        // id 가 "bad" 인 행은 SQL 오류, 나머지는 {id, name} 한 행
        when(queryService.execute(anyString(), anyString(), any(QueryRequest.class))).thenAnswer(invocation -> {
            QueryRequest request = invocation.getArgument(2);
            Object id = request.getContents().get("id");
            if("bad".equals(id)) {
                Map<String, Object> error = new HashMap<>();
                error.put("errorCode", 1064);
                error.put("message", "You have an error in your SQL syntax");
                return QueryResult.createQueryResult(QueryResultCode.FAILURE, new ArrayList<>(List.of(error)));
            }
            Map<String, Object> row = new HashMap<>();
            row.put("id", id);
            row.put("name", "n" + id);
            return QueryResult.createQueryResult(QueryResultCode.SUCCESS, new ArrayList<>(List.of(row)));
        });
    }

    private static RequestMessage.Header header() {
        RequestMessage.Header header = new RequestMessage.Header();
        header.setApplicationId("ehr");
        return header;
    }

    private static Map<String, Object> param(String id, String seq) {
        Map<String, Object> param = new HashMap<>();
        param.put("id", id);
        param.put("_seq", seq);
        return param;
    }

    @Test
    void 행마다_실행하고_결과에_seq_를_붙인다() {
        NodeResult result = queryExecutor.execute(null, "Q", header(), List.of(param("1", "1"), param("2", "2")));

        assertEquals(ResultType.SUCCESS, result.getResultType());
        assertNull(result.getMessage());
        assertEquals(2, result.getResults().size());
        assertEquals("2", result.getResults().get(1).get("_seq"));
        verify(queryService, times(2)).execute(anyString(), eq("Q"), any());
    }

    @Test
    void SQL_이_실패하면_노드가_실패하고_이유를_남긴다() {
        NodeResult result = queryExecutor.execute(null, "Q", header(), List.of(param("1", "1"), param("bad", "2"), param("3", "3")));

        assertEquals(ResultType.FAILURE, result.getResultType());
        assertTrue(result.getMessage().contains("2번째 IN 행"), result.getMessage());
        assertTrue(result.getMessage().contains("SQL syntax"), result.getMessage());
        // 나머지 행은 실행하고, 실패한 행의 오류도 결과에 남는다 (에러응답에서 보인다)
        verify(queryService, times(3)).execute(anyString(), eq("Q"), any());
        assertEquals(3, result.getResults().size());
        assertEquals(1064, result.getResults().get(1).get("errorCode"));
        assertEquals("2", result.getResults().get(1).get("_seq"));
    }

    @Test
    void IN_행이_없으면_실행하지_않는다() {
        NodeResult result = queryExecutor.execute(null, "Q", header(), List.of());

        assertEquals(ResultType.SUCCESS, result.getResultType());
        assertTrue(result.getResults().isEmpty());
        verifyNoInteractions(queryService);
    }

    @Test
    void 결과가_null_인_실패도_다룬다() {
        when(queryService.execute(anyString(), anyString(), any(QueryRequest.class))).thenReturn(QueryResult.createFailedMessage("연결 실패"));

        NodeResult result = queryExecutor.execute(null, "Q", header(), List.of(param("1", "1")));

        assertEquals(ResultType.FAILURE, result.getResultType());
        assertTrue(result.getMessage().contains("연결 실패"), result.getMessage());
        assertTrue(result.getResults().isEmpty());
    }

    @Test
    void 워크플로우에서_SQL_이_실패하면_뒤_노드로_오류행을_넘기지_않고_실패응답으로_끝난다() {
        long workflowId = 1L;
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        WorkflowNodeRepository workflowNodeRepository = mock(WorkflowNodeRepository.class);
        WorkflowEdgeRepository workflowEdgeRepository = mock(WorkflowEdgeRepository.class);
        NodeExecutorFactory factory = mock(NodeExecutorFactory.class);
        when(factory.instance(FunctionType.SQL)).thenReturn(queryExecutor);
        when(workflowRepository.findByApplicationIdAndWorkflowCode("ehr", "WF")).thenReturn(Optional.of(Workflow.builder()
                .applicationId("ehr").id(workflowId).workflowCode("WF").displayName("SQL").useAuthValidation(false).build()));
        when(workflowNodeRepository.findByWorkflowId(workflowId)).thenReturn(List.of(
                WorkflowNode.builder().workflowId(workflowId).nodeId("n1").functionName("Q").functionType(FunctionType.SQL).orderNum(1)
                        .requestMessageType(MessageType.SELECT).requestMessageId("REQ").responseMessageId("OUT").build()));
        when(workflowEdgeRepository.findByWorkflowId(workflowId)).thenReturn(List.of());

        WorkflowService service = new WorkflowService(workflowRepository, workflowNodeRepository, workflowEdgeRepository,
                mock(WorkflowConditionRepository.class), mock(WorkflowErrorResponseRepository.class), factory,
                new ConditionEvaluator(new ScriptEngine()), mock(WorkflowGuard.class), mock(ApplicationGuard.class),
                WorkflowProperties.defaults(), mock(WorkflowExecutionLogService.class), mock(WorkflowMergeRepository.class));

        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode("WF");
        RequestMessage request = new RequestMessage();
        request.setHeader(header);
        Map<String, List<Map<String, Object>>> body = new HashMap<>();
        body.put("REQ", new ArrayList<>(List.of(param("bad", "1"))));
        request.setBody(body);

        ResponseMessage response = service.execute(null, null, "ehr", request);

        assertNotEquals(com.prometis.appbuilder.app.dto.ResultType.SUCCESS, response.getResultType(), "예전에는 성공으로 끝났다");
        assertEquals("E-EXE-001", response.getCode(), "노드 하나가 모두 실패");
    }
}
