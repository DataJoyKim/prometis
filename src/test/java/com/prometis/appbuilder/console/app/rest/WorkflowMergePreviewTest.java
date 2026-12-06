package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.workflow.WorkflowProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 병합 상세 설정 팝업의 [테스트]: 저장하지 않은 설정으로 예시 행을 결합해 본다.
 */
class WorkflowMergePreviewTest {

    private WorkflowMergeRestController controller(int maxMergeRows) {
        WorkflowMergeRestController controller = new WorkflowMergeRestController();
        ReflectionTestUtils.setField(controller, "workflowProperties", new WorkflowProperties(null, null, null, maxMergeRows));
        return controller;
    }

    private static Map<String, Object> request(Map<String, Object> settings, Object input1, Object input2) {
        Map<String, Object> request = new HashMap<>();
        request.put("settings", settings);
        request.put("input1", input1);
        request.put("input2", input2);
        return request;
    }

    private static Map<String, Object> matching(String strategy) {
        Map<String, Object> settings = new HashMap<>();
        settings.put("mode", "MATCHING_FIELDS");
        settings.put("combineStrategy", strategy);
        settings.put("multipleMatches", "ALL");
        settings.put("matchFields", List.of(Map.of("input1Field", "empNo", "input2Field", "empNo")));
        return settings;
    }

    @Test
    @SuppressWarnings("unchecked")
    void 저장하지_않은_설정으로_결합해_본다() {
        ResponseEntity<?> response = controller(100000).preview("ehr", request(matching("KEEP_INPUT1"),
                List.of(Map.of("empNo", "1", "name", "홍"), Map.of("empNo", "2", "name", "김")),
                List.of(Map.of("empNo", "1", "dept", "인사"))));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertEquals(2, body.get("total"));
        assertEquals(false, body.get("truncated"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) body.get("rows");
        assertEquals("인사", rows.get(0).get("dept"));
        assertNull(rows.get(1).get("dept"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void 결과가_많으면_앞부분만_주고_전체_건수를_알려준다() {
        List<Map<String, Object>> many = new ArrayList<>();
        for(int i = 0; i < 30; i++) {
            many.add(Map.of("i", i));
        }
        Map<String, Object> settings = Map.of("mode", "ALL_COMBINATIONS");

        Map<String, Object> body = (Map<String, Object>) controller(100000).preview("ehr", request(settings, many, many)).getBody();
        assertEquals(900, body.get("total"));
        assertEquals(true, body.get("truncated"));
        assertEquals(WorkflowMergeRestController.PREVIEW_ROWS, ((List<?>) body.get("rows")).size());
    }

    @Test
    void 설정이_틀리거나_한도를_넘거나_행이_객체가_아니면_400() {
        Map<String, Object> noFields = new HashMap<>(matching("MATCHING_ONLY"));
        noFields.put("matchFields", List.of());
        assertEquals(HttpStatus.BAD_REQUEST, controller(100000).preview("ehr", request(noFields, List.of(), List.of())).getStatusCode());

        List<Map<String, Object>> rows = List.of(Map.of("a", 1), Map.of("a", 2), Map.of("a", 3));
        ResponseEntity<?> tooMany = controller(5).preview("ehr", request(Map.of("mode", "ALL_COMBINATIONS"), rows, rows));
        assertEquals(HttpStatus.BAD_REQUEST, tooMany.getStatusCode());
        assertTrue(String.valueOf(tooMany.getBody()).contains("max-merge-rows"));

        assertEquals(HttpStatus.BAD_REQUEST, controller(100000).preview("ehr", request(matching("MATCHING_ONLY"), List.of(1, 2), List.of())).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller(100000).preview("ehr", request(Map.of("mode", "ZIP"), List.of(), List.of())).getStatusCode());
    }
}
