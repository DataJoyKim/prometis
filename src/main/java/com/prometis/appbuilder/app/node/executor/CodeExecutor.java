package com.prometis.appbuilder.app.node.executor;

import com.prometis.appbuilder.app.code.CodeFunction;
import com.prometis.appbuilder.app.code.CodeFunctionRepository;
import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.executor.script.ScriptEngine;
import com.prometis.appbuilder.app.executor.script.ScriptEngineExecuteException;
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
 * 코드(CODE) 노드. 기능명(functionName)으로 등록된 코드(CodeFunction.codeName)의 JavaScript 를 ScriptEngine 으로 실행한다.
 *   IN  메시지선택 : params = 그 메시지의 행 배열 / 메시지없음 : params = [] / 모든메시지 : params = {메시지ID: 행 배열, ...}
 *   OUT 메시지선택 : 돌려준 배열(또는 객체 하나)을 그 메시지ID 로 담는다 / 메시지없음 : 담지 않는다
 *       모든메시지 : 돌려준 객체 {메시지ID: 행 배열(또는 객체 하나)} 의 키마다 그 메시지ID 로 담는다
 * 등록된 코드가 없거나, 스크립트가 비었거나, 실행 중 에러가 나거나, 모든메시지 OUT 인데 객체를 돌려주지 않으면 실패한 노드가 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CodeExecutor implements NodeExecutor {
    private final ScriptEngine scriptEngine;
    private final NodeConfig config;
    private final CodeFunctionRepository codeFunctionRepository;

    @Override
    public NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, List<Map<String, Object>> params) {
        return execute(user, functionName, header, new NodeInput(params, null, MessageType.SELECT));
    }

    @Override
    public NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, NodeInput input) {
        CodeFunction code = codeFunctionRepository.findByApplicationIdAndCodeName(header.getApplicationId(), functionName).orElse(null);
        if(code == null) {
            log.warn("등록된 코드가 없습니다. [{}]", functionName);
            return failure("등록된 코드가 없습니다. [" + functionName + "] 노드의 상세 설정에서 코드를 만들어 주세요.");
        }

        return executeScript(functionName, code.getScript(), input);
    }

    /**
     * 주어진 스크립트를 코드 노드 규칙(params, 돌려준 값 -> 행/메시지)으로 실행한다. 등록된 코드를 찾지 않는다.
     * MCP 시뮬레이션이 저장하지 않은 초안 스크립트(코드, 메시지 처리)를 실행할 때도 쓴다.
     */
    public NodeResult executeScript(String functionName, String script, NodeInput input) {
        CodeRunResult run = run(script, input.isAllMessages() ? input.messages() : input.rows());
        if(!run.success()) {
            log.warn("코드 실행 실패 [{}] {}", functionName, run.error());
            return failure(run.error());
        }

        if(MessageType.ALL.equals(input.outType())) {
            Map<String, List<Map<String, Object>>> messages = ScriptResults.messagesOf(run.result(), config.getRequestMessageSeqKey());
            if(messages == null) {
                String type = run.result() == null ? "null" : run.result().getClass().getSimpleName();
                log.warn("코드 [{}] 는 모든메시지(OUT)라 {{메시지ID: 행 배열}} 객체를 돌려줘야 합니다. [{}]", functionName, type);
                return failure("모든메시지(OUT) 코드 노드는 { 메시지ID: 행 배열 } 객체를 돌려줘야 합니다. [돌려준 값: " + type + "]");
            }
            return NodeResult.builder()
                    .resultType(ResultType.SUCCESS)
                    .results(new ArrayList<>())
                    .messages(messages)
                    .build();
        }

        return NodeResult.builder()
                .resultType(ResultType.SUCCESS)
                .results(ScriptResults.rowsOf(run.result(), config.getRequestMessageSeqKey()))
                .build();
    }

    /**
     * 스크립트를 실행만 하고 돌려준 값을 그대로 준다. 콘솔 코드 설정 화면의 테스트 실행에서도 쓴다 (저장하지 않은 스크립트).
     *
     * @param params 스크립트의 params. 행 배열이거나 {메시지ID: 행 배열} 객체
     */
    public CodeRunResult run(String script, Object params) {
        if(script == null || script.isBlank()) {
            return CodeRunResult.failure("코드가 비어 있습니다.");
        }
        try {
            return CodeRunResult.success(scriptEngine.executeWith(script, params));
        }
        catch (ScriptEngineExecuteException e) {
            String message = e.getMessage();
            if(e.getCause() != null && e.getCause().getMessage() != null) {
                message = e.getCause().getMessage();
            }
            return CodeRunResult.failure(message);
        }
    }

    private static NodeResult failure(String message) {
        return NodeResult.builder()
                .resultType(ResultType.FAILURE)
                .message(message)
                .results(new ArrayList<>())
                .messages(new LinkedHashMap<>())
                .build();
    }

    public record CodeRunResult(boolean success, Object result, String error) {
        static CodeRunResult success(Object result) {
            return new CodeRunResult(true, result, null);
        }

        static CodeRunResult failure(String error) {
            return new CodeRunResult(false, null, error);
        }
    }
}
