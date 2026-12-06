package com.prometis.appbuilder.app.workflow;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.executor.script.ScriptEngineExecuteException;
import com.prometis.appbuilder.app.node.*;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.workflow.code.BranchType;
import com.prometis.appbuilder.app.workflow.log.NodeExecutionTrace;
import com.prometis.appbuilder.app.workflow.log.WorkflowExecutionLogService;
import com.prometis.appbuilder.app.workflow.merge.MergeCombiner;
import com.prometis.appbuilder.app.workflow.merge.MergeSettings;
import com.prometis.appbuilder.platform.application.ApplicationGuard;
import com.prometis.appbuilder.platform.application.ApplicationNotFoundException;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;
import com.prometis.core.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(WorkflowProperties.class)
public class WorkflowService {
    // 응답 헤더로 알려주는 이번 실행의 ID (WorkflowExecutionLog.executionId)
    public static final String EXECUTION_ID_HEADER = "X-Workflow-Execution-Id";

    private final WorkflowRepository workflowRepository;
    private final WorkflowNodeRepository workflowNodeRepository;
    private final WorkflowEdgeRepository workflowEdgeRepository;
    private final WorkflowConditionRepository workflowConditionRepository;
    private final WorkflowErrorResponseRepository workflowErrorResponseRepository;
    private final NodeExecutorFactory nodeExecutorFactory;
    private final ConditionEvaluator conditionEvaluator;
    private final WorkflowGuard workflowGuard;
    private final ApplicationGuard applicationGuard;
    // 최대 실행 노드 수, 워크플로우 실행 노드의 최대 호출 깊이 (platform.workflow)
    private final WorkflowProperties workflowProperties;
    private final WorkflowExecutionLogService workflowExecutionLogService;
    private final WorkflowMergeRepository workflowMergeRepository;

    /**
     * 워크플로우를 실행하고, 결과(성공/실패/거부)와 상관없이 실행 로그를 남긴다.
     * 없는 애플리케이션으로 온 요청만 남기지 않는다(로그의 애플리케이션이 실제로 있어야 하므로).
     */
    public ResponseMessage execute(
            HttpServletRequest request,
            HttpServletResponse response,
            String applicationId,
            RequestMessage requestMessage
    ) {
        LocalDateTime executedAt = LocalDateTime.now();
        long startedNanos = System.nanoTime();
        AuthenticatedUser user = null;
        ResponseMessage result;

        try {
            applicationGuard.check(applicationId);
        }
        catch (ApplicationNotFoundException e) {
            WorkflowErrorMessage errorCode = WorkflowErrorMessage.NOT_FOUND_APP;
            return ResponseMessage.createErrorMessage(errorCode.getStatus(), errorCode.getCode(), errorCode.getMsg());
        }

        // 이 실행의 ID. 실행 로그와 노드 실행 로그를 묶고, 응답 헤더로 알려줘 빌더가 이번 실행의 노드 로그를 바로 찾는다
        String executionId = UUID.randomUUID().toString();
        NodeExecutionTrace trace = workflowExecutionLogService.startTrace(executionId);
        if(response != null) {
            response.setHeader(EXECUTION_ID_HEADER, executionId);
        }

        try {
            Workflow workflow = findWorkflow(applicationId, requestMessage);
            requestMessage.getHeader().setApplicationId(applicationId);
            requestMessage.getHeader().setTrace(trace);

            user = workflowGuard.check(request, applicationId, workflow);

            List<String> callChain = new ArrayList<>(List.of(workflow.getWorkflowCode()));

            result = executeFunction(requestMessage, user, createGraph(workflow), callChain);
        }
        catch (BusinessException e) {
            result = ResponseMessage.createErrorMessage(e.getStatus(), e.getCode(), e.getMsg());
        }
        catch (RuntimeException e) {
            // 예상하지 못한 예외는 그대로 올려 보내되, 실패한 실행으로 로그는 남긴다.
            ResponseMessage failed = ResponseMessage.createErrorMessage(500, "E-EXCEPTION", e.getClass().getSimpleName() + ": " + e.getMessage());
            recordExecution(request, applicationId, requestMessage, user, failed, executedAt, startedNanos, executionId, trace);
            throw e;
        }

        recordExecution(request, applicationId, requestMessage, user, result, executedAt, startedNanos, executionId, trace);
        return result;
    }

    private void recordExecution(
            HttpServletRequest request,
            String applicationId,
            RequestMessage requestMessage,
            AuthenticatedUser user,
            ResponseMessage result,
            LocalDateTime executedAt,
            long startedNanos,
            String executionId,
            NodeExecutionTrace trace
    ) {
        long durationMs = (System.nanoTime() - startedNanos) / 1_000_000;
        workflowExecutionLogService.record(request, applicationId, requestMessage, user, result, executedAt, durationMs, executionId, trace);
    }

    private Workflow findWorkflow(String applicationId, RequestMessage requestMessage) throws BusinessException {
        Optional<Workflow> opWorkflow = workflowRepository.findByApplicationIdAndWorkflowCode(applicationId, requestMessage.getHeader().getWorkflowCode());
        if(opWorkflow.isEmpty()) {
            throw new BusinessException(WorkflowErrorMessage.NOT_FOUND_WORKFLOW);
        }

        return opWorkflow.get();
    }

    private WorkflowGraph createGraph(Workflow workflow) {
        return WorkflowGraph.of(
                workflowNodeRepository.findByWorkflowId(workflow.getId()),
                workflowEdgeRepository.findByWorkflowId(workflow.getId()),
                workflowConditionRepository.findByWorkflowId(workflow.getId()),
                workflowErrorResponseRepository.findByWorkflowId(workflow.getId()),
                workflowMergeRepository.findByWorkflowId(workflow.getId())
        );
    }

    // 한 번의 실행에서 모으는 값. 응답에 담을 메시지ID 와 실행/실패한 노드 수.
    private static class RunContext {
        // 응답에 담을 메시지ID. 노드의 응답메시지ID와, 워크플로우 실행 노드가 받아온 하위 워크플로우의 응답 메시지ID 들이다.
        private final Set<String> responseMessageIds = new LinkedHashSet<>();
        private int executedCnt = 0;
        private int failureCnt = 0;
    }

    // 시작 노드부터 연결정보(WorkflowEdge)를 따라가며 실행한다.
    // 조건분기 노드는 걸린 조건의 가지 하나로만 이어지므로 나머지 가지의 노드는 실행되지 않는다.
    // callChain: 지금 실행중인 워크플로우까지의 호출 경로. 워크플로우 실행 노드의 순환 호출을 막는 데 쓴다.
    private ResponseMessage executeFunction(
            RequestMessage requestMessage,
            AuthenticatedUser user,
            WorkflowGraph graph,
            List<String> callChain
    ) throws BusinessException {
        Map<String, List<Map<String, Object>>> messageStorage = requestMessage.getBody();
        if(messageStorage == null) {
            messageStorage = new HashMap<>();
            requestMessage.setBody(messageStorage);
        }

        RunContext context = new RunContext();
        ResponseMessage stopped = walk(graph.getStartNode(), messageStorage, null, Set.of(), context, requestMessage, user, graph, callChain);
        if(stopped != null) {
            return stopped;
        }

        if(context.failureCnt == 0) {
            return ResponseMessage.createSuccessMessage(createResponseData(context.responseMessageIds, messageStorage));
        }
        else if(context.failureCnt < context.executedCnt) {
            return ResponseMessage.createErrorMessage(500, "E-EXE-002", "에러가 발생되었습니다.", messageStorage);
        }
        else {
            return ResponseMessage.createErrorMessage(500, "E-EXE-001", "에러가 발생되었습니다.", messageStorage);
        }
    }

    /**
     * start 부터 연결선을 따라 나가는 길이 없을 때까지 실행한다. 반복(LOOP) 노드의 반복 흐름도 이 메서드로 실행한다.
     *
     * @param storage 메시지 저장소. 노드가 읽고 쓴다
     * @param written 이 실행에서 노드가 쓴 메시지ID 를 모을 곳 (반복 흐름의 결과를 모을 때 쓴다). 필요 없으면 null
     * @param activeLoops 지금 반복중인 반복 노드들. 흐름이 이 노드로 돌아오면 거기서 멈춘다 (반복 한 번이 끝난 것)
     * @return 흐름을 끝까지 가지 않고 멈춰야 하는 응답(에러메시지 노드, 실패한 워크플로우 실행). 끝까지 갔으면 null
     */
    private ResponseMessage walk(
            WorkflowNode start,
            Map<String, List<Map<String, Object>>> storage,
            Set<String> written,
            Set<String> activeLoops,
            RunContext context,
            RequestMessage requestMessage,
            AuthenticatedUser user,
            WorkflowGraph graph,
            List<String> callChain
    ) throws BusinessException {
        int step = 0;
        WorkflowNode current = start;
        NodeExecutionTrace trace = requestMessage.getHeader().getTrace();
        String workflowCode = callChain.get(callChain.size() - 1);

        while(current != null) {
            // 반복 흐름에서 지금 반복중인 반복 노드로 되돌아오면 이 행의 반복이 끝난다 ("다음 행으로")
            if(activeLoops.contains(current.getNodeId())) {
                return null;
            }

            if(++step > workflowProperties.maxExecuteStep()) {
                throw new BusinessException(WorkflowErrorMessage.EXCEED_MAX_EXECUTE_STEP);
            }

            // IN 메시지: 메시지선택이면 그 메시지의 행, 메시지없음이면 빈 목록 (모든메시지는 아래 NodeInput 에서 저장소 사본을 넘긴다)
            List<Map<String, Object>> params = MessageType.SELECT.equals(current.inMessageType())
                    ? storage.get(current.getRequestMessageId())
                    : null;
            if(params == null) {
                params = new ArrayList<>();
            }

            // 노드 실행 로그: 들어온 요청 파라미터를 지금 남기고, 끝날 때 결과를 남긴다. 예외가 나면 실패로 남기고 그대로 올린다
            NodeExecutionTrace.Entry entry = NodeExecutionTrace.begin(trace, workflowCode, callChain.size(), current,
                    usesWholeStorage(current) ? storage : (current.isMerge() ? mergeInputsOf(graph, current, storage, params) : params));
            Step result;
            try {
                result = runNode(current, params, entry, storage, written, activeLoops, context, requestMessage, user, graph, callChain);
            }
            catch (BusinessException e) {
                entry.failure(e.getCode() + " " + e.getMsg(), null);
                throw e;
            }
            catch (RuntimeException e) {
                entry.failure(e);
                throw e;
            }

            if(result.stopped() != null) {
                return result.stopped();
            }
            current = result.next();
        }

        return null;
    }

    // 노드 하나를 실행한 결과. stopped 가 있으면 흐름을 그 응답으로 멈추고, 아니면 next 로 이어간다
    private record Step(WorkflowNode next, ResponseMessage stopped) {
        static Step next(WorkflowNode next) {
            return new Step(next, null);
        }

        static Step stop(ResponseMessage response) {
            return new Step(null, response);
        }
    }

    // 요청 파라미터로 메시지 저장소 전체를 받는 노드 (모든메시지 IN, 워크플로우 실행)
    private static boolean usesWholeStorage(WorkflowNode node) {
        return node.isWorkflowCall() || MessageType.ALL.equals(node.inMessageType());
    }

    private Step runNode(
            WorkflowNode current,
            List<Map<String, Object>> params,
            NodeExecutionTrace.Entry entry,
            Map<String, List<Map<String, Object>>> storage,
            Set<String> written,
            Set<String> activeLoops,
            RunContext context,
            RequestMessage requestMessage,
            AuthenticatedUser user,
            WorkflowGraph graph,
            List<String> callChain
    ) throws BusinessException {
        if(current.isCondition()) {
            ConditionBranch branch = nextOfCondition(graph, current, params);
            Map<String, Object> taken = new LinkedHashMap<>();
            taken.put("branch", branch.label());
            taken.put("branchId", branch.branchId());
            taken.put("nextNodeId", branch.next() == null ? null : branch.next().getNodeId());
            entry.success(taken);
            return Step.next(branch.next());
        }

        // 에러메시지 노드에 닿으면 뒤로 이어진 노드가 있더라도 더 실행하지 않고 설정된 에러응답으로 끝낸다.
        if(current.isErrorMessage()) {
            ResponseMessage errorResponse = errorResponseOf(graph, current, storage);
            entry.stopped("에러메시지 노드에서 흐름을 멈췄습니다. [" + errorResponse.getStatus() + " " + errorResponse.getCode() + "] "
                    + (errorResponse.getMessage() == null ? "" : errorResponse.getMessage()), errorResponse);
            return Step.stop(errorResponse);
        }

        if(current.isLoop()) {
            Set<String> loopWritten = new LinkedHashSet<>();
            ResponseMessage stopped = runLoop(current, params, storage, loopWritten, activeLoops, context, requestMessage, user, graph, callChain);
            if(written != null) {
                written.addAll(loopWritten);
            }
            if(stopped != null) {
                entry.stopped("반복 흐름 안에서 흐름이 멈췄습니다. [" + stopped.getCode() + "] "
                        + (stopped.getMessage() == null ? "" : stopped.getMessage()), null);
                return Step.stop(stopped);
            }
            Map<String, Object> loopResult = new LinkedHashMap<>();
            loopResult.put("rows", params.size());
            Map<String, Object> collected = new LinkedHashMap<>();
            for(String messageId : loopWritten) {
                collected.put(messageId, storage.get(messageId));
            }
            loopResult.put("messages", collected);
            entry.success(loopResult);
            return Step.next(graph.next(current, BranchType.DEFAULT));
        }

        if(current.isMerge()) {
            List<Map<String, Object>> merged = runMerge(graph, current, params, storage);
            storage.put(current.getResponseMessageId(), merged);
            record(context, written, List.of(current.getResponseMessageId()));
            context.executedCnt++;
            entry.success(merged);
            return Step.next(graph.next(current, BranchType.DEFAULT));
        }

        if(current.isWorkflowCall()) {
            ResponseMessage callResponse = callWorkflow(requestMessage, user, current, storage, callChain);

            // 실행한 워크플로우가 실패하면(에러메시지 노드 포함) 그 에러응답으로 이 워크플로우도 끝낸다.
            if(!com.prometis.appbuilder.app.dto.ResultType.SUCCESS.equals(callResponse.getResultType())) {
                entry.failure("실행한 워크플로우가 실패했습니다. [" + callResponse.getStatus() + " " + callResponse.getCode() + "] "
                        + (callResponse.getMessage() == null ? "" : callResponse.getMessage()), callResponse);
                return Step.stop(callResponse);
            }

            // 하위 워크플로우의 응답 메시지를 같은 메시지ID로 메시지 저장소에 담아 뒤의 노드가 이어서 쓴다.
            if(callResponse.getContents() != null) {
                storage.putAll(callResponse.getContents());
                record(context, written, callResponse.getContents().keySet());
            }
            context.executedCnt++;
            entry.success(callResponse.getContents());

            return Step.next(graph.next(current, BranchType.DEFAULT));
        }

        NodeExecutor executor = nodeExecutorFactory.instance(current.getFunctionType());

        // 모든메시지(ALL)를 쓰는 노드(메시지 처리, 코드)만 NodeInput 입구로 부른다. 나머지는 예전처럼 행 목록으로 부른다
        boolean usesAllMessages = MessageType.ALL.equals(current.inMessageType()) || MessageType.ALL.equals(current.outMessageType());
        NodeResult result = usesAllMessages
                ? executor.execute(user, current.getFunctionName(), requestMessage.getHeader(), nodeInputOf(current, params, storage))
                : executor.execute(user, current.getFunctionName(), requestMessage.getHeader(), params);

        Object responseData = MessageType.ALL.equals(current.outMessageType()) ? result.getMessages() : result.getResults();
        if(ResultType.FAILURE.equals(result.getResultType())) {
            context.failureCnt++;
            entry.failure(failureMessageOf(result), responseData);
        }
        else {
            entry.success(responseData);
        }

        // OUT 메시지: 메시지선택이면 그 메시지ID 로, 모든메시지면 돌려준 메시지ID 마다 담는다. 메시지없음이면 담지 않는다
        switch (current.outMessageType()) {
            case SELECT -> {
                storage.put(current.getResponseMessageId(), result.getResults());
                record(context, written, List.of(current.getResponseMessageId()));
            }
            case ALL -> {
                if(result.getMessages() != null) {
                    storage.putAll(result.getMessages());
                    record(context, written, result.getMessages().keySet());
                }
            }
            case NONE -> {
            }
        }
        context.executedCnt++;

        return Step.next(graph.next(current, BranchType.DEFAULT));
    }

    private static NodeInput nodeInputOf(WorkflowNode node, List<Map<String, Object>> params, Map<String, List<Map<String, Object>>> storage) {
        return new NodeInput(
                params,
                MessageType.ALL.equals(node.inMessageType()) ? new LinkedHashMap<>(storage) : null,
                node.outMessageType());
    }

    // 실패한 노드의 이유. 실행기가 메시지를 주면 그것을, 아니면 돌려준 행의 message 값을 쓴다
    private static String failureMessageOf(NodeResult result) {
        if(result.getMessage() != null && !result.getMessage().isBlank()) {
            return result.getMessage();
        }
        if(result.getResults() != null) {
            for(Map<String, Object> row : result.getResults()) {
                Object message = row == null ? null : row.get("message");
                if(message != null && !String.valueOf(message).isBlank()) {
                    return String.valueOf(message);
                }
            }
        }
        return "노드가 실패를 돌려줬습니다.";
    }

    private static void record(RunContext context, Set<String> written, Collection<String> messageIds) {
        context.responseMessageIds.addAll(messageIds);
        if(written != null) {
            written.addAll(messageIds);
        }
    }

    /**
     * 반복(LOOP) 노드. IN 메시지의 행마다 반복 흐름(EACH 연결선)을 실행한다.
     *  - 반복마다 OUT 메시지(메시지선택)에 지금 행 하나를 담는다. 반복 흐름의 노드는 이 메시지를 IN 으로 고른다.
     *  - 반복 흐름 안에서 노드가 쓴 메시지는 반복마다 새로 쓰고, 다 돌면 모든 반복의 행을 이어 붙여 저장소에 담는다.
     *    (반복 흐름의 노드는 지금 반복에서 앞 노드가 만든 행만 본다)
     *  - 반복 흐름이 에러메시지 노드에 닿거나 실행한 워크플로우가 실패하면 반복을 멈추고 그 응답으로 끝낸다.
     *  - 반복 흐름은 나가는 연결선이 없는 노드에서 끝나거나, 마지막 노드에서 이 반복 노드로 되돌아오면(빌더의 "다음 행 ↺") 끝난다.
     *  - 행이 없으면 반복 흐름은 실행하지 않는다. 반복을 다 돌면 DEFAULT 연결선(완료)으로 이어간다.
     */
    private ResponseMessage runLoop(
            WorkflowNode loop,
            List<Map<String, Object>> rows,
            Map<String, List<Map<String, Object>>> storage,
            Set<String> written,
            Set<String> activeLoops,
            RunContext context,
            RequestMessage requestMessage,
            AuthenticatedUser user,
            WorkflowGraph graph,
            List<String> callChain
    ) throws BusinessException {
        if(rows.size() > workflowProperties.maxLoopCount()) {
            throw new BusinessException(WorkflowErrorMessage.EXCEED_MAX_LOOP_COUNT);
        }

        WorkflowNode bodyStart = graph.next(loop, BranchType.EACH);
        String itemMessageId = loop.getResponseMessageId();
        Map<String, List<Map<String, Object>>> collected = new LinkedHashMap<>();
        // 반복 흐름이 이 반복 노드로 되돌아오면(마지막 노드 -> 반복 노드) 그 행의 반복을 끝낸다
        Set<String> bodyLoops = new HashSet<>(activeLoops);
        bodyLoops.add(loop.getNodeId());

        if(bodyStart != null) {
            NodeExecutionTrace trace = requestMessage.getHeader().getTrace();
            int rowNo = 0;
            for(Map<String, Object> row : rows) {
                Map<String, List<Map<String, Object>>> iteration = new HashMap<>(storage);
                if(itemMessageId != null && !itemMessageId.isBlank()) {
                    iteration.put(itemMessageId, new ArrayList<>(List.of(new LinkedHashMap<>(row))));
                }

                Set<String> iterationWritten = new LinkedHashSet<>();
                // 노드 실행 로그에 몇 번째 행의 반복인지 남긴다
                NodeExecutionTrace.enterLoopRow(trace, ++rowNo);
                ResponseMessage stopped;
                try {
                    stopped = walk(bodyStart, iteration, iterationWritten, bodyLoops, context, requestMessage, user, graph, callChain);
                }
                finally {
                    NodeExecutionTrace.exitLoopRow(trace);
                }
                if(stopped != null) {
                    return stopped;
                }

                for(String messageId : iterationWritten) {
                    List<Map<String, Object>> iterationRows = iteration.get(messageId);
                    collected.computeIfAbsent(messageId, key -> new ArrayList<>())
                            .addAll(iterationRows == null ? List.of() : iterationRows);
                }
            }
        }

        storage.putAll(collected);
        record(context, written, collected.keySet());
        context.executedCnt++;
        return null;
    }

    /**
     * 워크플로우 실행(WORKFLOW) 노드. 기능코드(functionName)의 워크플로우를 같은 애플리케이션에서 찾아 이어서 실행한다.
     * 하위 워크플로우는 지금까지의 메시지 저장소 사본을 요청 본문으로 받으므로, 자기가 읽는 메시지ID 를 그대로 찾는다.
     * 호출한 워크플로우 안에서의 실행이라 인증, 권한, IP, 도메인 검사는 처음 호출된 워크플로우에서 한 번만 한다.
     * 콘솔 저장에서 순환 호출을 막지만, 저장 뒤에 워크플로우가 바뀌는 경우를 위해 실행할 때도 호출 경로로 한 번 더 막는다.
     */
    private ResponseMessage callWorkflow(
            RequestMessage requestMessage,
            AuthenticatedUser user,
            WorkflowNode node,
            Map<String, List<Map<String, Object>>> messageStorage,
            List<String> callChain
    ) throws BusinessException {
        String targetCode = node.getFunctionName();
        if(callChain.contains(targetCode)) {
            throw new BusinessException(WorkflowErrorMessage.CIRCULAR_WORKFLOW_CALL);
        }
        if(callChain.size() >= workflowProperties.maxCallDepth()) {
            throw new BusinessException(WorkflowErrorMessage.EXCEED_MAX_CALL_DEPTH);
        }

        String applicationId = requestMessage.getHeader().getApplicationId();
        Workflow target = workflowRepository.findByApplicationIdAndWorkflowCode(applicationId, targetCode)
                .orElseThrow(() -> new BusinessException(WorkflowErrorMessage.NOT_FOUND_CALL_WORKFLOW));

        RequestMessage.Header header = new RequestMessage.Header();
        header.setWorkflowCode(targetCode);
        header.setObjectCode(requestMessage.getHeader().getObjectCode());
        header.setLocaleCode(requestMessage.getHeader().getLocaleCode());
        header.setApplicationId(applicationId);
        header.setFiles(requestMessage.getHeader().getFiles());
        header.setTrace(requestMessage.getHeader().getTrace());

        RequestMessage callRequest = new RequestMessage();
        callRequest.setHeader(header);
        callRequest.setBody(new HashMap<>(messageStorage));

        List<String> nextChain = new ArrayList<>(callChain);
        nextChain.add(targetCode);

        return executeFunction(callRequest, user, createGraph(target), nextChain);
    }

    /**
     * 병합(MERGE) 노드. Input 1(IN 메시지)과 Input 2(설정의 input2MessageId) 메시지의 행을 설정대로 결합한다.
     * 흐름은 한 갈래씩 차례로 실행되므로, 이 노드에 닿았을 때 앞 노드들이 만든 메시지는 이미 이 실행의 메시지 저장소에 있다.
     * 따로 기다리거나 모아둘 것이 없고, 다른 실행과 섞이지도 않는다. 없는 메시지는 빈 메시지(행 없음)로 본다.
     */
    private List<Map<String, Object>> runMerge(
            WorkflowGraph graph,
            WorkflowNode node,
            List<Map<String, Object>> input1,
            Map<String, List<Map<String, Object>>> storage
    ) throws BusinessException {
        WorkflowMerge merge = graph.mergeOf(node);
        MergeSettings settings;
        try {
            settings = merge == null ? null : merge.toSettings();
        }
        catch (IllegalArgumentException e) {
            settings = null;
        }
        if(settings == null || settings.violation() != null
                || node.getResponseMessageId() == null || node.getResponseMessageId().isBlank()) {
            throw new BusinessException(WorkflowErrorMessage.NOT_SETTING_MERGE);
        }

        try {
            return MergeCombiner.combine(settings, input1, storage.get(settings.input2MessageId()), workflowProperties.maxMergeRows());
        }
        catch (MergeCombiner.TooManyRowsException e) {
            throw new BusinessException(WorkflowErrorMessage.EXCEED_MAX_MERGE_ROWS);
        }
    }

    // 노드 실행 로그에 남길 병합 노드의 입력: {Input 1 메시지ID: 행, Input 2 메시지ID: 행}
    private static Map<String, Object> mergeInputsOf(
            WorkflowGraph graph,
            WorkflowNode node,
            Map<String, List<Map<String, Object>>> storage,
            List<Map<String, Object>> input1
    ) {
        Map<String, Object> inputs = new LinkedHashMap<>();
        inputs.put(node.getRequestMessageId() == null ? "input1" : node.getRequestMessageId(), input1);
        WorkflowMerge merge = graph.mergeOf(node);
        String input2 = merge == null ? null : merge.getInput2MessageId();
        if(input2 != null && !input2.isBlank()) {
            inputs.put(input2, storage.getOrDefault(input2, List.of()));
        }
        return inputs;
    }

    // 조건은 if, else if ... 순서대로 판정해서 처음 참이 된 가지로 흐른다. 전부 거짓이면 else 가지로 흐른다.
    private ConditionBranch nextOfCondition(
            WorkflowGraph graph,
            WorkflowNode condition,
            List<Map<String, Object>> params
    ) throws BusinessException {
        int index = 0;
        for(WorkflowCondition workflowCondition : graph.conditionsOf(condition)) {
            if(evaluate(workflowCondition.getConditionExpression(), params)) {
                return new ConditionBranch(workflowCondition.getBranchId(), index == 0 ? "if" : "else if " + index,
                        graph.nextCase(condition, workflowCondition.getBranchId()));
            }
            index++;
        }

        return new ConditionBranch(null, "else", graph.nextElse(condition));
    }

    // 조건분기에서 고른 가지 (노드 실행 로그에 남긴다)
    private record ConditionBranch(String branchId, String label, WorkflowNode next) {
    }

    private ResponseMessage errorResponseOf(
            WorkflowGraph graph,
            WorkflowNode node,
            Map<String, List<Map<String, Object>>> messageStorage
    ) throws BusinessException {
        WorkflowErrorResponse errorResponse = graph.errorResponseOf(node);
        if(errorResponse == null) {
            throw new BusinessException(WorkflowErrorMessage.NOT_SETTING_ERROR_RESPONSE);
        }

        return errorResponse.toResponseMessage(messageStorage, node.getRequestMessageId());
    }

    private boolean evaluate(String conditionExpression, List<Map<String, Object>> params) throws BusinessException {
        try {
            return conditionEvaluator.evaluate(conditionExpression, params);
        }
        catch (ScriptEngineExecuteException e) {
            throw new BusinessException(WorkflowErrorMessage.FAILURE_CONDITION_EVALUATE);
        }
    }

    private static Map<String, List<Map<String, Object>>> createResponseData(
            Set<String> responseMessageIds,
            Map<String, List<Map<String, Object>>> messageStorage
    ) {
        Map<String, List<Map<String, Object>>> responseData = new HashMap<>();
        for(String responseMessageId : responseMessageIds) {
            responseData.put(responseMessageId, messageStorage.get(responseMessageId));
        }

        return responseData;
    }
}
