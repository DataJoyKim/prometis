package com.prometis.appbuilder.console.app.deploy.dsl;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ViewActionRuleTest {
    private static final String TOAST = "[{\"orderNum\": \"1\", \"handlerType\": \"TOAST\", \"handlerContent\": \"\"}]";

    private static List<DslIssue> check(String json) throws Exception {
        return ViewActionRule.check("p", DslJson.read(json));
    }

    private static List<DslIssue> workflow(String contents) throws Exception {
        return check("{\"type\": \"WORKFLOW\", \"contents\": {\"workflowCode\": \"W\", " + contents + "}}");
    }

    private static long errors(List<DslIssue> issues) {
        return issues.stream().filter(DslIssue::isError).count();
    }

    @Test
    void 올바른_액션은_문제가_없다() throws Exception {
        assertEquals(List.of(), workflow("\"requestMessages\": [{\"messageId\": \"a\", \"columnSet\": \"{\\\"_status\\\":\\\"D\\\"}\"}], "
                + "\"resultHandler\": [{\"handlerType\": \"DATA_BINDING\", \"handlerContent\": \"{\\\"messageId\\\":\\\"a\\\"}\"}], \"failureHandler\": " + TOAST));
        assertEquals(List.of(), workflow("\"resultHandler\": [], \"failureHandler\": []"));
        assertEquals(List.of(), check("{\"type\": \"SCRIPT\", \"contents\": null}"));
    }

    @Test
    void 실패_처리가_없으면_알리기만_한다() throws Exception {
        List<DslIssue> issues = workflow("\"resultHandler\": " + TOAST);
        assertEquals(1, issues.size());
        assertFalse(issues.get(0).isError());
        assertTrue(issues.get(0).message().contains("failureHandler"));
    }

    @Test
    void 화면을_멈추게_하는_액션은_오류다() throws Exception {
        assertEquals(1, errors(check("{\"type\": \"SAVE\"}")));
        assertEquals(1, errors(check("{\"type\": \"WORKFLOW\", \"contents\": null}")));
        assertEquals(1, errors(check("{\"type\": \"WORKFLOW\", \"contents\": {}}")));
        assertEquals(1, errors(workflow("\"failureHandler\": [], \"resultHandler\": {\"handlerType\": \"TOAST\"}")));
        assertEquals(1, errors(workflow("\"failureHandler\": [], \"resultHandler\": [{\"handlerType\": \"DATA_BINDING\", \"handlerContent\": {\"messageId\": \"a\"}}]")));
        assertEquals(1, errors(workflow("\"failureHandler\": [], \"resultHandler\": [{\"handlerType\": \"ACTION\", \"handlerContent\": \"\"}]")));
        assertEquals(1, errors(workflow("\"failureHandler\": [], \"resultHandler\": [], \"requestMessages\": [{\"messageId\": \"a\", \"columnSet\": \"x=1\"}]")));
    }
}
