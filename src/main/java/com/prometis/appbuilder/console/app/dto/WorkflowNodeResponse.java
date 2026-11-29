package com.prometis.appbuilder.console.app.dto;

import com.prometis.appbuilder.app.node.code.ErrorResolveType;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter @AllArgsConstructor @Builder
public class WorkflowNodeResponse {
    private Long id;
    private Long workflowId;
    private String nodeId;
    private String functionName;
    private String displayName;
    private FunctionType functionType;
    private ErrorResolveType errorResolveType;
    private Integer orderNum;
    private Boolean isLogging;
    private String requestMessageId;
    private String responseMessageId;
    private MessageType requestMessageType;
    private MessageType responseMessageType;
    private Integer positionX;
    private Integer positionY;

}
