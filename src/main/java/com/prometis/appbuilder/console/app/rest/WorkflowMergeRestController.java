package com.prometis.appbuilder.console.app.rest;

import com.prometis.appbuilder.app.workflow.WorkflowMerge;
import com.prometis.appbuilder.app.workflow.WorkflowMergeRepository;
import com.prometis.appbuilder.app.workflow.WorkflowProperties;
import com.prometis.appbuilder.app.workflow.merge.MergeCombiner;
import com.prometis.appbuilder.app.workflow.merge.MergeSettings;
import com.prometis.appbuilder.console.app.AppConsoleWorkflowScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 병합(MERGE) 노드의 설정 조회와, 상세설정 팝업의 테스트(미리보기). 저장은 노드/연결정보와 함께 통째로 갈아끼워야 해서
 * /console/api/workflow/save 에서 처리한다.
 */
@RestController("console.WorkflowMergeRestController")
@RequestMapping("/{applicationId}/console/api/workflow-merge")
public class WorkflowMergeRestController {
    @Autowired
    private WorkflowMergeRepository repository;
    @Autowired
    private AppConsoleWorkflowScope appConsoleWorkflowScope;
    @Autowired
    private WorkflowProperties workflowProperties;

    /** 미리보기 응답에 담는 최대 행 수 (전체 건수는 total 로 준다) */
    public static final int PREVIEW_ROWS = 200;

    /**
     * 저장하지 않은 병합 설정으로 예시 Input 1 / Input 2 행을 결합해 본다. 실행과 같은 MergeCombiner, 같은 결과 행 한도를 쓴다.
     * 요청: {settings:{input2MessageId, mode, combineStrategy, multipleMatches, matchFields}, input1:[{...}], input2:[{...}]}
     * 응답: {total, rows(앞 PREVIEW_ROWS 행), truncated}. 설정이 틀리거나 한도를 넘으면 400 {message}
     */
    @PostMapping("/preview")
    @SuppressWarnings("unchecked")
    public ResponseEntity<?> preview(@PathVariable("applicationId") String applicationId, @RequestBody Map<String, Object> params) {
        Object settingsParam = params.get("settings");
        if(!(settingsParam instanceof Map)) {
            return badRequest("병합 설정이 없습니다.");
        }

        MergeSettings settings;
        try {
            settings = MergeSettings.fromRequest((Map<String, Object>) settingsParam);
        }
        catch (IllegalArgumentException e) {
            return badRequest(e.getMessage());
        }
        // 미리보기는 Input 2 메시지ID 없이도 해 볼 수 있게 한다 (예시 행을 직접 넣는다)
        if(settings.input2MessageId() == null || settings.input2MessageId().isBlank()) {
            settings = new MergeSettings("input2", settings.mode(), settings.strategy(), settings.multipleMatches(), settings.matchFields());
        }
        String violation = settings.violation();
        if(violation != null) {
            return badRequest(violation);
        }

        List<Map<String, Object>> input1;
        List<Map<String, Object>> input2;
        try {
            input1 = rowsOf(params.get("input1"), "Input 1");
            input2 = rowsOf(params.get("input2"), "Input 2");
        }
        catch (IllegalArgumentException e) {
            return badRequest(e.getMessage());
        }

        List<Map<String, Object>> merged;
        try {
            merged = MergeCombiner.combine(settings, input1, input2, workflowProperties.maxMergeRows());
        }
        catch (MergeCombiner.TooManyRowsException e) {
            return badRequest(e.getMessage() + " (platform.workflow.max-merge-rows)");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", merged.size());
        result.put("rows", merged.size() > PREVIEW_ROWS ? merged.subList(0, PREVIEW_ROWS) : merged);
        result.put("truncated", merged.size() > PREVIEW_ROWS);
        return ResponseEntity.ok(result);
    }

    // 예시 행: 행(객체)의 배열. 객체 하나만 주면 한 행으로 본다
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rowsOf(Object value, String label) {
        if(value == null) {
            return List.of();
        }
        if(value instanceof Map) {
            return List.of((Map<String, Object>) value);
        }
        if(!(value instanceof List)) {
            throw new IllegalArgumentException(label + " 은(는) 행(객체)의 배열이어야 합니다.");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for(Object row : (List<Object>) value) {
            if(row != null && !(row instanceof Map)) {
                throw new IllegalArgumentException(label + " 의 행은 객체여야 합니다. [" + row + "]");
            }
            rows.add((Map<String, Object>) row);
        }
        return rows;
    }

    private static ResponseEntity<?> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }

    @GetMapping("")
    public ResponseEntity<?> get(@PathVariable("applicationId") String applicationId, @RequestParam("workflowId") Long workflowId) {
        if(!appConsoleWorkflowScope.owns(applicationId, workflowId)) {
            return ResponseEntity.ok(List.of());
        }

        List<Map<String, Object>> results = new ArrayList<>();
        for(WorkflowMerge merge : repository.findByWorkflowId(workflowId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("nodeId", merge.getNodeId());
            row.put("input2MessageId", merge.getInput2MessageId());
            row.put("mode", merge.getMode());
            row.put("combineStrategy", merge.getCombineStrategy());
            row.put("multipleMatches", merge.getMultipleMatches());
            List<Map<String, String>> fields = new ArrayList<>();
            for(MergeSettings.MatchField field : safeFields(merge)) {
                Map<String, String> f = new LinkedHashMap<>();
                f.put("input1Field", field.input1Field());
                f.put("input2Field", field.input2Field());
                fields.add(f);
            }
            row.put("matchFields", fields);
            results.add(row);
        }
        return ResponseEntity.ok(results);
    }

    private static List<MergeSettings.MatchField> safeFields(WorkflowMerge merge) {
        try {
            return MergeSettings.matchFieldsFromJson(merge.getMatchFields());
        }
        catch (IllegalArgumentException e) {
            return List.of();
        }
    }
}
