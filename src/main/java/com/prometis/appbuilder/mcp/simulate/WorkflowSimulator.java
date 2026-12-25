package com.prometis.appbuilder.mcp.simulate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.node.NodeExecutor;
import com.prometis.appbuilder.app.node.NodeInput;
import com.prometis.appbuilder.app.node.NodeResult;
import com.prometis.appbuilder.app.node.ConditionEvaluator;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.node.executor.CodeExecutor;
import com.prometis.appbuilder.app.workflow.WorkflowGraph;
import com.prometis.appbuilder.app.workflow.WorkflowProperties;
import com.prometis.appbuilder.app.workflow.WorkflowRunner;
import com.prometis.appbuilder.app.workflow.log.NodeExecutionTrace;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFolder;
import com.prometis.appbuilder.console.app.deploy.dsl.DslImporter;
import com.prometis.appbuilder.console.app.deploy.dsl.DslIssue;
import com.prometis.appbuilder.console.app.deploy.dsl.DslJson;
import com.prometis.appbuilder.mcp.McpProperties;
import com.prometis.appbuilder.mcp.tool.DslCheckService;
import com.prometis.appbuilder.mcp.tool.McpToolException;
import com.prometis.core.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 초안 DSL 의 워크플로우를 실제 엔진(WorkflowRunner)으로 실행해 본다. 아무것도 저장하지 않고 바깥을 부르지 않는다.
 *
 *  - 그래프: 이 애플리케이션의 지금 정의에 초안을 덮은 DSL 에서 만든다 (워크플로우 실행 노드의 대상도 같은 DSL 에서만 찾는다)
 *  - SQL/엔티티/REST 호출/알림/파일/플러그인: MockNodeExecutor (mocks)
 *  - 코드/메시지 처리: 같은 DSL 의 script.js 를 실제 스크립트 엔진으로 실행 (시간 제한 그대로)
 *  - 조건분기/반복/병합/워크플로우 실행/에러메시지: 엔진이 그대로 실행
 *  - 인증/권한/IP/도메인 검사와 실행 로그는 없다. 노드 실행 기록(trace)은 메모리에만 두고 결과로 돌려준다
 *  - 운영과 같은 한도(노드 수, 반복 행, 호출 깊이, 병합 행)에 더해 전체 시간 제한(platform.mcp.simulation-timeout-seconds)
 */
@Service
@RequiredArgsConstructor
public class WorkflowSimulator {
    static final int TRACE_DATA_LENGTH = 20_000;
    static final int TRACE_MAX_NODES = 500;

    private final DslCheckService checkService;
    private final CodeExecutor codeExecutor;
    private final ConditionEvaluator conditionEvaluator;
    private final WorkflowProperties workflowProperties;
    private final McpProperties properties;
    private final ObjectMapper objectMapper;

    public record Simulation(ResponseMessage response, List<NodeExecutionTrace.Entry> trace, int droppedNodes,
                             List<MockNodeExecutor.UnmockedCall> unmockedCalls, List<DslIssue> errors, String failure) {
    }

    static class SimulationTimeoutException extends RuntimeException {
        SimulationTimeoutException(String message) {
            super(message);
        }
    }

    @Transactional(readOnly = true)
    public Simulation simulate(String applicationId, JsonNode arguments) {
        String workflowCode = arguments.path("workflowCode").asText("").trim();
        if(workflowCode.isEmpty()) {
            throw new McpToolException("workflowCode 를 넣어주세요.");
        }
        Map<String, List<Map<String, Object>>> body = readRequest(arguments.path("request"));
        Map<String, JsonNode> mocks = MockNodeExecutor.readMocks(arguments.path("mocks"));

        DslCheckService.Overlay overlay = checkService.overlay(applicationId, arguments, false);
        List<DslIssue> errors = checkService.check(applicationId, overlay).issues().stream().filter(DslIssue::isError).toList();
        if(!errors.isEmpty()) {
            return new Simulation(null, List.of(), 0, List.of(), errors, null);
        }

        Map<String, String> dsl = overlay.resultContents();
        Map<String, WorkflowGraph> graphs = new HashMap<>();
        WorkflowRunner.GraphSource graphSource = (appId, code) -> {
            if(!applicationId.equals(appId)) {
                return null;
            }
            return graphs.computeIfAbsent(code, c -> {
                String content = dsl.get(DslFolder.WORKFLOW.path() + "/" + c + DslFolder.FILE_EXTENSION);
                if(content == null) {
                    return null;
                }
                try {
                    return DslImporter.graphOf(DslJson.read(content));
                }
                catch (Exception e) {
                    throw new McpToolException("워크플로우 '" + c + "' DSL 을 읽지 못했습니다: " + e.getMessage());
                }
            });
        };

        WorkflowGraph graph = graphSource.find(applicationId, workflowCode);
        if(graph == null) {
            throw new McpToolException("워크플로우 '" + workflowCode + "' 가 초안과 이 애플리케이션 정의에 없습니다.");
        }

        Map<String, Integer> callCounts = new HashMap<>();
        List<MockNodeExecutor.UnmockedCall> unmocked = new ArrayList<>();
        Map<FunctionType, NodeExecutor> executors = new EnumMap<>(FunctionType.class);
        for(FunctionType type : MockNodeExecutor.MOCKED) {
            executors.put(type, new MockNodeExecutor(type, mocks, callCounts, unmocked));
        }
        executors.put(FunctionType.CODE, scriptExecutor(dsl, DslFolder.CODE, "코드"));
        executors.put(FunctionType.MESSAGE_PROCESSOR, scriptExecutor(dsl, DslFolder.MESSAGE_PROCESSOR, "메시지 처리"));

        long deadline = System.nanoTime() + properties.simulationTimeoutSeconds() * 1_000_000_000L;
        WorkflowRunner.StepGuard guard = () -> {
            if(System.nanoTime() > deadline) {
                throw new SimulationTimeoutException("시뮬레이션 시간 제한(" + properties.simulationTimeoutSeconds() + "초)을 넘었습니다.");
            }
        };

        WorkflowRunner runner = new WorkflowRunner(graphSource, type -> {
            NodeExecutor executor = executors.get(type);
            if(executor == null) {
                throw new IllegalStateException("시뮬레이션에서 실행할 수 없는 노드 종류입니다. [" + type + "]");
            }
            return executor;
        }, guard, conditionEvaluator, workflowProperties);

        NodeExecutionTrace trace = new NodeExecutionTrace("simulation", TRACE_DATA_LENGTH, TRACE_MAX_NODES);
        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode(workflowCode);
        header.setApplicationId(applicationId);
        header.setTrace(trace);
        RequestMessage request = new RequestMessage();
        request.setHeader(header);
        request.setBody(body);

        ResponseMessage response = null;
        String failure = null;
        try {
            response = runner.run(request, null, graph, new ArrayList<>(List.of(workflowCode)));
        }
        catch (BusinessException e) {
            response = ResponseMessage.createErrorMessage(e.getStatus(), e.getCode(), e.getMsg());
        }
        catch (SimulationTimeoutException | McpToolException e) {
            failure = e.getMessage();
        }
        catch (RuntimeException e) {
            // 운영이면 500 E-EXCEPTION 으로 끝나는 경우
            response = ResponseMessage.createErrorMessage(500, "E-EXCEPTION", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return new Simulation(response, trace.getEntries(), trace.getDropped(), unmocked, List.of(), failure);
    }

    // 초안 DSL 의 script.js 로 실행한다 (코드, 메시지 처리). 없으면 운영처럼 실패한 노드
    private NodeExecutor scriptExecutor(Map<String, String> dsl, DslFolder folder, String label) {
        return new NodeExecutor() {
            @Override
            public NodeResult execute(com.prometis.appbuilder.security.domain.AuthenticatedUser user, String functionName,
                                      RequestMessage.Header header, List<Map<String, Object>> params) {
                return execute(user, functionName, header, new NodeInput(params, null, MessageType.SELECT));
            }

            @Override
            public NodeResult execute(com.prometis.appbuilder.security.domain.AuthenticatedUser user, String functionName,
                                      RequestMessage.Header header, NodeInput input) {
                String script = dsl.get(folder.path() + "/" + functionName + "/" + DslFolder.SCRIPT_FILE_NAME);
                if(script == null) {
                    return NodeResult.builder().resultType(ResultType.FAILURE).results(new ArrayList<>()).messages(new LinkedHashMap<>())
                            .message(label + " [" + functionName + "] 가 초안과 이 애플리케이션 정의에 없습니다.").build();
                }
                return codeExecutor.executeScript(functionName, script, input);
            }
        };
    }

    @SuppressWarnings("unchecked")
    private Map<String, List<Map<String, Object>>> readRequest(JsonNode node) {
        Map<String, List<Map<String, Object>>> body = new HashMap<>();
        if(node == null || node.isMissingNode() || node.isNull()) {
            return body;
        }
        if(!node.isObject()) {
            throw new McpToolException("request 는 {메시지ID: [행...]} 객체여야 합니다.");
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while(fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode rows = field.getValue();
            if(!rows.isArray()) {
                throw new McpToolException("request '" + field.getKey() + "' 는 행 배열이어야 합니다. 행 하나도 [ {...} ] 로 씁니다.");
            }
            List<Map<String, Object>> list = new ArrayList<>();
            for(JsonNode row : rows) {
                if(!row.isObject()) {
                    throw new McpToolException("request '" + field.getKey() + "' 의 행은 객체여야 합니다.");
                }
                list.add(objectMapper.convertValue(row, LinkedHashMap.class));
            }
            body.put(field.getKey(), list);
        }
        return body;
    }
}
