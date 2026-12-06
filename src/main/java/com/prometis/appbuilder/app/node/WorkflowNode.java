package com.prometis.appbuilder.app.node;

import com.prometis.appbuilder.app.node.code.ErrorResolveType;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.NodeMessagePolicy;
import jakarta.persistence.*;
import lombok.*;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table
@Entity
public class WorkflowNode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "WORKFLOW_ID", nullable = false)
    private Long workflowId;

    // 워크플로우 안에서 노드를 식별하는 값. WorkflowEdge 가 이 값으로 노드를 연결한다.
    // 저장 시 노드를 전부 지우고 다시 넣기 때문에 DB id 는 매번 바뀐다. 그래서 연결정보는 id 가 아니라 nodeId 를 쓴다.
    @Column(length = 100)
    private String nodeId;

    @Column(nullable = false, length = 100)
    private String functionName;

    // 기능유형은 계속 늘어나므로 컨버터로 문자열 컬럼에 담는다.
    // @Enumerated 는 허용값 ENUM 컬럼/CHECK 제약을 만들고 ddl-auto update 가 늘려주지 않아, 유형을 추가하면 기존 DB 저장이 깨진다.
    @Convert(converter = FunctionType.Converter.class)
    @Column(nullable = false, length = 100)
    private FunctionType functionType;

    @Enumerated(EnumType.STRING)
    @Column(length = 100)
    private ErrorResolveType errorResolveType;

    // 연결정보가 없는 예전 워크플로우를 직선 흐름으로 해석할 때의 순서이자, 빌더 화면의 표시 순서.
    @Column
    private Integer orderNum;

    @Column
    private Boolean isLogging;

    @Column(length = 100)
    private String requestMessageId;

    @Column(length = 100)
    private String responseMessageId;

    // IN/OUT 메시지 유형. 비어 있으면(이 설정 이전에 저장된 노드) 노드 종류의 기본값으로 본다 (NodeMessagePolicy)
    // 값을 추가해도 기존 DB 가 깨지지 않도록 허용값 제약 없는 문자열 컬럼으로 만든다 (WorkflowEdge.branchType 과 같은 이유)
    @Enumerated(EnumType.STRING)
    @Column(length = 20, columnDefinition = "varchar(20)")
    private MessageType requestMessageType;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, columnDefinition = "varchar(20)")
    private MessageType responseMessageType;

    // 빌더 캔버스에서의 노드 위치. 실행에는 쓰이지 않고, 화면을 다시 열었을 때 배치를 그대로 되살리는 용도다.
    @Column
    private Integer positionX;

    @Column
    private Integer positionY;

    public boolean isCondition() {
        return FunctionType.CONDITION.equals(functionType);
    }

    public boolean isErrorMessage() {
        return FunctionType.ERROR_MESSAGE.equals(functionType);
    }

    // 다른 워크플로우를 실행하는 노드. 기능코드(functionName)가 실행할 워크플로우코드다.
    public boolean isWorkflowCall() {
        return FunctionType.WORKFLOW.equals(functionType);
    }

    // 실제로 쓰는 IN 메시지 유형. 저장된 값이 없거나 이 노드 종류에서 쓸 수 없는 값이면 기본값
    public MessageType inMessageType() {
        return NodeMessagePolicy.resolveIn(functionType, requestMessageType);
    }

    public MessageType outMessageType() {
        return NodeMessagePolicy.resolveOut(functionType, responseMessageType);
    }

    // 반복 노드. IN 메시지의 행마다 EACH 연결선의 흐름을 실행하고, 다 돌면 DEFAULT 연결선으로 이어간다.
    public boolean isLoop() {
        return FunctionType.LOOP.equals(functionType);
    }

    // 병합 노드. IN 메시지(Input 1)와 병합 설정의 두 번째 메시지(Input 2)의 행을 결합해 OUT 메시지에 담는다 (WorkflowMerge)
    public boolean isMerge() {
        return FunctionType.MERGE.equals(functionType);
    }

    public boolean isFile() {
        return FunctionType.FILE.equals(functionType);
    }

    public void update(
            Long workflowId,
            String nodeId,
            String functionName,
            FunctionType functionType,
            Integer orderNum,
            Boolean isLogging,
            String requestMessageId,
            String responseMessageId,
            MessageType requestMessageType,
            MessageType responseMessageType,
            Integer positionX,
            Integer positionY
    ) {
        this.workflowId = workflowId;
        this.nodeId = nodeId;
        this.functionName = functionName;
        this.functionType = functionType;
        this.orderNum = orderNum;
        this.isLogging = isLogging;
        this.requestMessageId = requestMessageId;
        this.responseMessageId = responseMessageId;
        this.requestMessageType = requestMessageType;
        this.responseMessageType = responseMessageType;
        this.positionX = positionX;
        this.positionY = positionY;
    }
}
