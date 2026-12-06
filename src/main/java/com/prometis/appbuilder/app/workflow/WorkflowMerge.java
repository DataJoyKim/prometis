package com.prometis.appbuilder.app.workflow;

import com.prometis.appbuilder.app.workflow.merge.MergeMode;
import com.prometis.appbuilder.app.workflow.merge.MergeMultipleMatches;
import com.prometis.appbuilder.app.workflow.merge.MergeSettings;
import com.prometis.appbuilder.app.workflow.merge.MergeStrategy;
import jakarta.persistence.*;
import lombok.*;

/**
 * 병합(MERGE) 노드의 설정. 노드 하나에 한 행이다.
 * Input 1 은 노드의 IN 메시지(requestMessageId), Input 2 는 input2MessageId, 결합 결과는 노드의 OUT 메시지(responseMessageId)에 담긴다.
 * matchFields 는 필드 일치 방식의 조건 목록 [{input1Field, input2Field}] 을 JSON 으로 담는다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table
@Entity
public class WorkflowMerge {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "WORKFLOW_ID", nullable = false)
    private Long workflowId;

    @Column(nullable = false, length = 100)
    private String nodeId;

    @Column(length = 100)
    private String input2MessageId;

    // 값을 추가해도 기존 DB 가 깨지지 않도록 허용값 제약 없는 문자열 컬럼으로 만든다 (WorkflowNode.requestMessageType 과 같은 이유)
    @Enumerated(EnumType.STRING)
    @Column(length = 30, columnDefinition = "varchar(30)")
    private MergeMode mode;

    @Enumerated(EnumType.STRING)
    @Column(length = 30, columnDefinition = "varchar(30)")
    private MergeStrategy combineStrategy;

    @Enumerated(EnumType.STRING)
    @Column(length = 30, columnDefinition = "varchar(30)")
    private MergeMultipleMatches multipleMatches;

    @Column(length = 4000)
    private String matchFields;

    public static WorkflowMerge of(Long workflowId, String nodeId, MergeSettings settings) {
        return WorkflowMerge.builder()
                .workflowId(workflowId)
                .nodeId(nodeId)
                .input2MessageId(settings.input2MessageId())
                .mode(settings.mode())
                .combineStrategy(settings.strategy())
                .multipleMatches(settings.multipleMatches())
                .matchFields(MergeSettings.matchFieldsToJson(settings.matchFields()))
                .build();
    }

    public MergeSettings toSettings() {
        return new MergeSettings(input2MessageId, mode, combineStrategy, multipleMatches, MergeSettings.matchFieldsFromJson(matchFields));
    }
}
