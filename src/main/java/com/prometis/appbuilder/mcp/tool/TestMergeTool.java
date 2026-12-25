package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.app.workflow.WorkflowProperties;
import com.prometis.appbuilder.app.workflow.merge.MergeCombiner;
import com.prometis.appbuilder.app.workflow.merge.MergeSettings;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class TestMergeTool implements McpTool {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int PREVIEW_ROWS = 50;

    private final WorkflowProperties workflowProperties;

    @Override
    public String name() {
        return "test_merge";
    }

    @Override
    public String title() {
        return "병합 테스트";
    }

    @Override
    public String description() {
        return "병합(MERGE) 노드 설정(워크플로우 DSL 의 merges 항목과 같은 모양)으로 두 예시 메시지를 실제 병합기로 결합해 본다. 결과 행 수와 앞쪽 행을 돌려준다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "settings", Schemas.jsonObject("{mode, combineStrategy, multipleMatches, matchFields: [{input1Field, input2Field}]}"),
                "input1", Schemas.jsonArray("Input 1 행 배열"),
                "input2", Schemas.jsonArray("Input 2 행 배열")), List.of("settings"));
    }

    @Override
    public McpScope scope() {
        return McpScope.VALIDATE;
    }

    @Override
    @SuppressWarnings("unchecked")
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        if(!arguments.path("settings").isObject()) {
            throw new McpToolException("settings 를 넣어주세요.");
        }
        Map<String, Object> settingsParam = MAPPER.convertValue(arguments.path("settings"), LinkedHashMap.class);
        if(settingsParam.get("input2MessageId") == null) {
            settingsParam.put("input2MessageId", "input2");
        }

        MergeSettings settings;
        try {
            settings = MergeSettings.fromRequest(settingsParam);
        }
        catch (IllegalArgumentException e) {
            throw new McpToolException("병합 설정이 올바르지 않습니다: " + e.getMessage());
        }
        String violation = settings.violation();
        if(violation != null) {
            throw new McpToolException(violation);
        }

        List<Map<String, Object>> input1 = rows(arguments.path("input1"), "input1");
        List<Map<String, Object>> input2 = rows(arguments.path("input2"), "input2");
        List<Map<String, Object>> merged;
        try {
            merged = MergeCombiner.combine(settings, input1, input2, workflowProperties.maxMergeRows());
        }
        catch (MergeCombiner.TooManyRowsException e) {
            return McpToolResult.text("결과: **실패** — 결과 행이 한도(" + workflowProperties.maxMergeRows() + ")를 넘습니다. 운영에서는 E-WORKFLOW-020.");
        }

        List<Map<String, Object>> head = merged.subList(0, Math.min(PREVIEW_ROWS, merged.size()));
        return McpToolResult.text("결과: " + merged.size() + "행" + (merged.size() > PREVIEW_ROWS ? " (앞 " + PREVIEW_ROWS + "행)" : "")
                + "\n\n```json\n" + Texts.cut(Texts.json(head), 8_000) + "\n```");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(JsonNode node, String name) {
        if(node.isMissingNode() || node.isNull()) {
            return new ArrayList<>();
        }
        if(!node.isArray()) {
            throw new McpToolException(name + " 는 행 배열이어야 합니다.");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for(JsonNode row : node) {
            if(!row.isObject()) {
                throw new McpToolException(name + " 의 행은 객체여야 합니다.");
            }
            rows.add(MAPPER.convertValue(row, LinkedHashMap.class));
        }
        return rows;
    }
}
