package com.prometis.appbuilder.app.node.executor;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.message.MessageProcessorRequest;
import com.prometis.appbuilder.app.message.MessageProcessorResult;
import com.prometis.appbuilder.app.message.MessageProcessorService;
import com.prometis.appbuilder.app.message.code.MessageProcessorResultCode;
import com.prometis.appbuilder.app.node.NodeConfig;
import com.prometis.appbuilder.app.node.NodeExecutor;
import com.prometis.appbuilder.app.node.NodeInput;
import com.prometis.appbuilder.app.node.NodeResult;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 메시지 처리 노드. IN/OUT 메시지 유형을 모두 쓸 수 있는 유일한 노드다.
 *   IN  메시지선택 : params = 그 메시지의 행 배열 / 메시지없음 : params = [] / 모든메시지 : params = {메시지ID: 행 배열, ...}
 *   OUT 메시지선택 : 돌려준 배열(또는 객체 하나)을 그 메시지ID 로 담는다 / 메시지없음 : 담지 않는다
 *       모든메시지 : 돌려준 객체 {메시지ID: 행 배열(또는 객체 하나)} 의 키마다 그 메시지ID 로 담는다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageProcessorExecutor implements NodeExecutor {
    private final MessageProcessorService messageProcessorService;
    private final NodeConfig config;

    @Override
    public NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, List<Map<String, Object>> params) {
        return execute(user, functionName, header, new NodeInput(params, null, MessageType.SELECT));
    }

    @Override
    public NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, NodeInput input) {
        MessageProcessorRequest request = MessageProcessorRequest.builder()
                .contents(input.rows())
                .messages(input.messages())
                .build();

        MessageProcessorResult result = messageProcessorService.execute(header.getApplicationId(), functionName, request);
        boolean success = MessageProcessorResultCode.SUCCESS.equals(result.getResultCode());

        if(MessageType.ALL.equals(input.outType())) {
            Map<String, List<Map<String, Object>>> messages = success ? messagesOf(result.getContent()) : null;
            String message = !success ? errorMessageOf(result.getContent())
                    : (messages == null ? "모든메시지(OUT) 메시지 처리는 { 메시지ID: 행 배열 } 객체를 돌려줘야 합니다." : null);
            return NodeResult.builder()
                    .resultType(success && messages != null ? ResultType.SUCCESS : ResultType.FAILURE)
                    .results(new ArrayList<>())
                    .messages(messages == null ? new LinkedHashMap<>() : messages)
                    .message(message)
                    .build();
        }

        return NodeResult.builder()
                .resultType(success ? ResultType.SUCCESS : ResultType.FAILURE)
                .results(rowsOf(result.getContent()))
                .message(success ? null : errorMessageOf(result.getContent()))
                .build();
    }

    // 실패한 메시지 처리 결과: [{errorCode, message}]
    private static String errorMessageOf(Object content) {
        if(content instanceof List<?> rows && !rows.isEmpty() && rows.get(0) instanceof Map<?, ?> row && row.get("message") != null) {
            return String.valueOf(row.get("message"));
        }
        return "메시지 처리 실행에 실패했습니다.";
    }

    private List<Map<String, Object>> rowsOf(Object resultObj) {
        return ScriptResults.rowsOf(resultObj, config.getRequestMessageSeqKey());
    }

    // 모든메시지 OUT: 스크립트가 {메시지ID: 행 배열(또는 객체 하나)} 을 돌려줘야 한다. 객체가 아니면 실패(null)
    private Map<String, List<Map<String, Object>>> messagesOf(Object resultObj) {
        Map<String, List<Map<String, Object>>> messages = ScriptResults.messagesOf(resultObj, config.getRequestMessageSeqKey());
        if(messages == null) {
            log.warn("모든메시지(OUT) 메시지 처리는 {{메시지ID: 행 배열}} 객체를 돌려줘야 합니다. [{}]",
                    resultObj == null ? "null" : resultObj.getClass().getSimpleName());
        }
        return messages;
    }
}
