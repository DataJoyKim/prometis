package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.app.executor.script.ScriptEngineExecuteException;
import com.prometis.appbuilder.app.node.ConditionEvaluator;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class TestConditionTool implements McpTool {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ConditionEvaluator conditionEvaluator;

    @Override
    public String name() {
        return "test_condition";
    }

    @Override
    public String title() {
        return "조건식 테스트";
    }

    @Override
    public String description() {
        return "조건분기 노드의 조건식을 실제 조건 판정기로 판정해 본다. params 는 IN 메시지의 행 배열. 빈 배열, 컬럼 없음 같은 경계도 확인한다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "expression", Schemas.string("조건식 (한 줄 식, 또는 return 이 있는 여러 줄 스크립트)"),
                "params", Schemas.jsonArray("IN 메시지의 행 배열")), List.of("expression"));
    }

    @Override
    public McpScope scope() {
        return McpScope.VALIDATE;
    }

    @Override
    @SuppressWarnings("unchecked")
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String expression = arguments.path("expression").asText("");
        JsonNode paramsNode = arguments.path("params");
        List<Map<String, Object>> params = new ArrayList<>();
        if(!paramsNode.isMissingNode() && !paramsNode.isNull()) {
            if(!paramsNode.isArray()) {
                throw new McpToolException("params 는 행(객체) 배열이어야 합니다.");
            }
            for(JsonNode row : paramsNode) {
                if(!row.isObject()) {
                    throw new McpToolException("params 의 행은 객체여야 합니다.");
                }
                params.add(MAPPER.convertValue(row, LinkedHashMap.class));
            }
        }

        try {
            boolean result = conditionEvaluator.evaluate(expression, params);
            return McpToolResult.text("결과: **" + result + "** (" + (result ? "이 가지로 간다" : "다음 조건 또는 else 로 간다") + ")");
        }
        catch (ScriptEngineExecuteException e) {
            String message = e.getCause() != null && e.getCause().getMessage() != null ? e.getCause().getMessage() : e.getMessage();
            return McpToolResult.text("결과: **오류** — " + message + "\n운영에서는 워크플로우가 E-WORKFLOW-005 로 멈춘다.");
        }
    }
}
