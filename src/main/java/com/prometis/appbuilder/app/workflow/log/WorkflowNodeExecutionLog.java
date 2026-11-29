package com.prometis.appbuilder.app.workflow.log;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 노드 실행 로그. 워크플로우 실행(WorkflowExecutionLog, 같은 executionId) 한 번에서 실행된 노드마다 한 줄이다.
 * 워크플로우 실행 노드로 부른 하위 워크플로우의 노드도 같은 executionId 로 남고, workflowCode/depth 로 구분한다.
 * 반복 흐름 안의 노드는 반복마다 한 줄씩 남고 loopPath 로 몇 번째 행인지 구분한다.
 *
 * 요청 파라미터(requestData)와 응답(responseData)은 실행 시점의 값을 JSON 으로 남긴다. 디버깅용이라 개인정보가 들어갈 수 있으므로
 * 보관 기간(platform.log.retention-days)이 지나면 다른 로그와 함께 지운다. 너무 크면 platform.log.node.max-data-length 에서 자른다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(indexes = {
        @Index(name = "WF_NODE_LOG_IX1", columnList = "applicationId,executionId"),
        @Index(name = "WF_NODE_LOG_IX2", columnList = "executedDate")
})
@Entity
public class WorkflowNodeExecutionLog {
    public static final int ERROR_MESSAGE_MAX_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    // WorkflowExecutionLog.executionId
    @Column(nullable = false, length = 36)
    private String executionId;
    // 이 실행 안에서 노드가 시작된 순서 (1부터)
    @Column(nullable = false)
    private Integer seq;
    // 노드가 속한 워크플로우. 워크플로우 실행 노드로 부른 하위 워크플로우의 노드면 그 워크플로우 코드다
    @Column(length = 100)
    private String workflowCode;
    // 처음 호출된 워크플로우가 1, 그 안에서 부른 워크플로우가 2 ...
    @Column
    private Integer depth;
    // 반복 흐름 안이면 몇 번째 행인지 (1부터). 반복 안의 반복은 "2/3" 처럼 바깥부터 적는다. 반복 밖이면 비어 있다
    @Column(length = 100)
    private String loopPath;
    @Column(length = 100)
    private String nodeId;
    @Column(length = 100)
    private String functionType;
    @Column(length = 100)
    private String functionName;
    @Column
    private Long userId;
    @Column(length = 200)
    private String userName;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20)")
    private NodeExecutionResult resultType;
    @Column(length = ERROR_MESSAGE_MAX_LENGTH)
    private String errorMessage;
    // 노드로 들어온 요청 파라미터 (JSON)
    @Lob
    private String requestData;
    @Column
    private Boolean requestTruncated;
    // 노드의 응답 (JSON). 실패여도 노드가 돌려준 값이 있으면 남긴다
    @Lob
    private String responseData;
    @Column
    private Boolean responseTruncated;
    @Column(nullable = false)
    private LocalDateTime startedAt;
    @Column
    private Long durationMs;
    @Column(nullable = false)
    private LocalDate executedDate;
}
