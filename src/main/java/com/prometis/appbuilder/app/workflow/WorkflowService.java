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

            result = runner().run(requestMessage, user, createGraph(workflow), callChain);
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

    // 운영 실행: 워크플로우 정의는 DB 에서, 노드 실행기는 NodeExecutorFactory 에서 찾는다
    private WorkflowRunner runner() {
        return new WorkflowRunner(
                (applicationId, workflowCode) -> workflowRepository.findByApplicationIdAndWorkflowCode(applicationId, workflowCode)
                        .map(this::createGraph)
                        .orElse(null),
                nodeExecutorFactory::instance,
                WorkflowRunner.StepGuard.NONE,
                conditionEvaluator,
                workflowProperties);
    }
}
