package com.prometis.appbuilder.app.workflow.log;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.dto.ResponseMessage;
import com.prometis.appbuilder.app.log.AccessLogWriter;
import com.prometis.appbuilder.app.log.AccessUserResolver;
import com.prometis.appbuilder.app.util.ClientIpResolver;
import com.prometis.appbuilder.app.workflow.code.WorkflowTrigger;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 애플리케이션별 워크플로우 실행 로그. 누가(userId) 언제(executedAt) 어떤 경로로(triggerType) 실행했고 결과가 어땠는지 남긴다.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(NodeLogProperties.class)
public class WorkflowExecutionLogService {
    private final WorkflowExecutionLogRepository workflowExecutionLogRepository;
    private final WorkflowNodeExecutionLogRepository workflowNodeExecutionLogRepository;
    private final AccessUserResolver accessUserResolver;
    private final AccessLogWriter accessLogWriter;
    private final NodeLogProperties nodeLogProperties;

    /**
     * 노드 실행 로그를 모을 곳을 만든다. 노드 로그를 껐으면 null (노드 실행은 기록하지 않는다).
     */
    public NodeExecutionTrace startTrace(String executionId) {
        if(!nodeLogProperties.enabled()) {
            return null;
        }
        return new NodeExecutionTrace(executionId, nodeLogProperties.maxDataLength(), nodeLogProperties.maxNodesPerExecution());
    }

    /**
     * 실행 로그 한 줄과, trace 가 있으면 그 노드 실행 로그들을 한 트랜잭션에 저장한다.
     */
    public void record(
            HttpServletRequest request,
            String applicationId,
            RequestMessage requestMessage,
            AuthenticatedUser user,
            ResponseMessage response,
            LocalDateTime executedAt,
            long durationMs,
            String executionId,
            NodeExecutionTrace trace
    ) {
        accessLogWriter.write("워크플로우 실행", () -> {
            RequestMessage.Header header = requestMessage == null ? null : requestMessage.getHeader();
            AuthenticatedUser actor = accessUserResolver.resolve(request, user);
            WorkflowTrigger trigger = header == null || header.getTrigger() == null ? WorkflowTrigger.WEB : header.getTrigger();

            Long userId = actor == null ? null : actor.getUserId();
            String userName = actor == null ? null : AccessLogWriter.truncate(actor.getUserName(), 200);

            workflowExecutionLogRepository.save(WorkflowExecutionLog.builder()
                    .applicationId(applicationId)
                    .executionId(executionId)
                    .workflowCode(header == null ? null : AccessLogWriter.truncate(header.getWorkflowCode(), 100))
                    .triggerType(trigger)
                    .objectCode(header == null ? null : AccessLogWriter.truncate(header.getObjectCode(), 100))
                    .userId(userId)
                    .userName(userName)
                    .clientIp(AccessLogWriter.truncate(ClientIpResolver.resolve(request), 64))
                    .resultType(response.getResultType() == null ? "ERROR" : response.getResultType().name())
                    .status(response.getStatus())
                    .code(AccessLogWriter.truncate(response.getCode(), 50))
                    .message(AccessLogWriter.truncate(response.getMessage(), WorkflowExecutionLog.MESSAGE_MAX_LENGTH))
                    .durationMs(durationMs)
                    .nodeLogDropped(trace == null || trace.getDropped() == 0 ? null : trace.getDropped())
                    .executedAt(executedAt)
                    .executedDate(executedAt.toLocalDate())
                    .build());

            if(trace != null && !trace.getEntries().isEmpty()) {
                workflowNodeExecutionLogRepository.saveAll(trace.getEntries().stream()
                        .map(entry -> entry.toLog(applicationId, userId, userName))
                        .toList());
            }
        });
    }
}
