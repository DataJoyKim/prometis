package com.prometis.appbuilder.app.node;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;

import java.util.List;
import java.util.Map;

public interface NodeExecutor {
    NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, List<Map<String, Object>> params);

    /**
     * WorkflowService 가 부르는 입구. 메시지선택/메시지없음만 쓰는 노드는 행 목록으로 위의 execute 를 그대로 부른다.
     * 모든메시지(ALL)를 쓰는 노드(메시지 처리)는 이 메서드를 다시 정의한다.
     */
    default NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, NodeInput input) {
        return execute(user, functionName, header, input.rows());
    }
}
