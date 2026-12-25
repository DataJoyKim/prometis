package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.app.node.NodeInput;
import com.prometis.appbuilder.app.node.NodeResult;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.node.executor.CodeExecutor;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 코드/메시지 처리 스크립트를 노드와 같은 규칙으로 실행한다 (두 노드는 같은 방식으로 실행된다). 저장하지 않은 스크립트를 쓴다.
 */
@Component
@RequiredArgsConstructor
public class TestScriptTool implements McpTool {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final CodeExecutor codeExecutor;

    @Override
    public String name() {
        return "test_script";
    }

    @Override
    public String title() {
        return "스크립트 테스트 (코드, 메시지 처리)";
    }

    @Override
    public String description() {
        return "코드(CODE) 또는 메시지 처리(MESSAGE_PROCESSOR) 노드의 script.js 를 서버 스크립트 엔진에서 노드와 같은 규칙으로 실행해 OUT 메시지를 돌려준다. "
                + "inType SELECT 면 params 는 행 배열, ALL 이면 {메시지ID: 행 배열}. outType 은 SELECT 또는 ALL. 실행 시간 제한이 있다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "script", Schemas.string("script.js 내용 (함수 본문, return 한 값이 결과)"),
                "params", Schemas.any("inType SELECT: 행 배열 / ALL: {메시지ID: 행 배열}"),
                "inType", Schemas.stringEnum("IN 메시지 유형 (기본 SELECT)", List.of("SELECT", "ALL", "NONE")),
                "outType", Schemas.stringEnum("OUT 메시지 유형 (기본 SELECT)", List.of("SELECT", "ALL", "NONE"))), List.of("script"));
    }

    @Override
    public McpScope scope() {
        return McpScope.VALIDATE;
    }

    @Override
    @SuppressWarnings("unchecked")
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String script = arguments.path("script").asText("");
        MessageType inType = typeOf(arguments.path("inType").asText("SELECT"));
        MessageType outType = typeOf(arguments.path("outType").asText("SELECT"));
        JsonNode params = arguments.path("params");

        NodeInput input;
        if(MessageType.ALL.equals(inType)) {
            if(!params.isMissingNode() && !params.isNull() && !params.isObject()) {
                throw new McpToolException("inType ALL 의 params 는 {메시지ID: 행 배열} 객체여야 합니다.");
            }
            Map<String, List<Map<String, Object>>> messages = params.isObject() ? MAPPER.convertValue(params, LinkedHashMap.class) : new LinkedHashMap<>();
            input = new NodeInput(new ArrayList<>(), messages, outType);
        }
        else {
            List<Map<String, Object>> rows = new ArrayList<>();
            if(MessageType.SELECT.equals(inType) && !params.isMissingNode() && !params.isNull()) {
                if(!params.isArray()) {
                    throw new McpToolException("inType SELECT 의 params 는 행 배열이어야 합니다.");
                }
                rows = MAPPER.convertValue(params, ArrayList.class);
            }
            input = new NodeInput(rows, null, outType);
        }

        long started = System.nanoTime();
        NodeResult result = codeExecutor.executeScript("test", script, input);
        long ms = (System.nanoTime() - started) / 1_000_000;

        if(ResultType.FAILURE.equals(result.getResultType())) {
            return McpToolResult.text("결과: **실패** (" + ms + "ms) — " + result.getMessage() + "\n운영에서는 이 노드가 실패한다.");
        }
        Object out = MessageType.ALL.equals(outType) ? result.getMessages() : result.getResults();
        return McpToolResult.text("결과: **성공** (" + ms + "ms)" + (MessageType.NONE.equals(outType) ? " — OUT NONE 이라 저장되지 않는다" : "")
                + "\n\n```json\n" + Texts.cut(Texts.json(out), 8_000) + "\n```");
    }

    private static MessageType typeOf(String value) {
        try {
            return MessageType.valueOf(value);
        }
        catch (IllegalArgumentException e) {
            throw new McpToolException("메시지 유형은 SELECT, ALL, NONE 중 하나입니다. [" + value + "]");
        }
    }
}
