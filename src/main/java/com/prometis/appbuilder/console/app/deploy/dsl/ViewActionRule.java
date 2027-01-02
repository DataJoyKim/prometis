package com.prometis.appbuilder.console.app.deploy.dsl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 화면 액션(ViewAction) 내용 검사. 런타임(actions/*.js)은 화면을 열 때 모든 액션을 등록하므로,
 * 읽을 수 없는 액션이 하나만 있어도 화면 전체가 그려지지 않는다. 그런 것은 ERROR, 동작은 하지만 빠진 것은 WARNING.
 */
final class ViewActionRule {
    private static final String WORKFLOW = "WORKFLOW";
    private static final Set<String> TYPES = Set.of(WORKFLOW, "SCRIPT", "NEW_DATA");
    private static final Set<String> HANDLER_TYPES = Set.of("DATA_BINDING", "TOAST", "ALERT", "ACTION");
    // 처리 내용에 꼭 있어야 하는 값
    private static final Map<String, String> REQUIRED_CONTENT = Map.of("DATA_BINDING", "messageId", "ACTION", "actionName");

    private final String path;
    private final List<DslIssue> issues = new ArrayList<>();

    private ViewActionRule(String path) {
        this.path = path;
    }

    static List<DslIssue> check(String path, JsonNode action) {
        ViewActionRule rule = new ViewActionRule(path);
        rule.check(action);
        return rule.issues;
    }

    private void check(JsonNode action) {
        String type = action.path("type").asText("");
        if(!TYPES.contains(type)) {
            error("액션 유형(type)은 WORKFLOW, SCRIPT, NEW_DATA 중 하나여야 합니다. [" + type + "]");
            return;
        }
        if(type.equals("SCRIPT")) {
            return;
        }
        JsonNode contents = action.path("contents");
        if(!contents.isObject()) {
            error(type + " 액션에는 contents 객체가 있어야 합니다.");
            return;
        }
        if(!type.equals(WORKFLOW)) {
            return;
        }
        if(contents.path("workflowCode").asText("").isBlank()) {
            error("contents.workflowCode 가 없어 실행할 워크플로우를 알 수 없습니다.");
        }
        for(JsonNode message : rows(contents, "requestMessages")) {
            checkJsonText("contents.requestMessages 의 columnSet", message.get("columnSet"));
        }
        checkHandlers(contents, "resultHandler", "성공해도 화면에 아무것도 반영하거나 알리지 않습니다.");
        checkHandlers(contents, "failureHandler", "실패해도 사용자에게 알리지 않습니다.");
    }

    private void checkHandlers(JsonNode contents, String name, String whenMissing) {
        if(isBlank(contents.get(name))) {
            warning("contents." + name + " 가 없습니다. " + whenMissing
                    + " 예: [{\"orderNum\": \"1\", \"handlerType\": \"TOAST\", \"handlerContent\": \"\"}]");
            return;
        }
        for(JsonNode handler : rows(contents, name)) {
            String type = handler.path("handlerType").asText("");
            if(!HANDLER_TYPES.contains(type)) {
                warning("contents." + name + " 의 handlerType '" + type + "' 은 없는 유형이라 무시됩니다. DATA_BINDING, TOAST, ALERT, ACTION 중에서 쓰세요.");
                continue;
            }
            String where = "contents." + name + " 의 " + type + " handlerContent";
            JsonNode content = checkJsonText(where, handler.get("handlerContent"));
            String required = REQUIRED_CONTENT.get(type);
            if(content != null && required != null && content.path(required).asText("").isBlank()) {
                error(where + " 에 " + required + " 가 없습니다.");
            }
        }
    }

    private JsonNode rows(JsonNode contents, String name) {
        JsonNode rows = contents.get(name);
        if(!isBlank(rows) && !rows.isArray()) {
            error("contents." + name + " 는 배열이어야 합니다.");
        }
        return contents.path(name);
    }

    // JSON 을 담은 문자열인지 본다. 읽은 객체를 돌려주고(비어 있으면 빈 객체), 잘못됐으면 오류를 남기고 null
    private JsonNode checkJsonText(String where, JsonNode value) {
        try {
            if(isBlank(value)) {
                return DslJson.read("{}");
            }
            JsonNode parsed = value.isTextual() ? DslJson.read(value.asText()) : null;
            if(parsed != null && parsed.isObject()) {
                return parsed;
            }
        }
        catch (JsonProcessingException ignored) {
            // 아래에서 알린다
        }
        error(where + " 는 JSON 객체를 담은 문자열이어야 합니다. 예: \"{\\\"messageId\\\":\\\"empList\\\"}\"");
        return null;
    }

    private static boolean isBlank(JsonNode value) {
        return value == null || value.isNull() || (value.isTextual() && value.asText().isBlank());
    }

    private void error(String message) {
        issues.add(DslIssue.error(path, message));
    }

    private void warning(String message) {
        issues.add(DslIssue.warning(path, message));
    }
}
