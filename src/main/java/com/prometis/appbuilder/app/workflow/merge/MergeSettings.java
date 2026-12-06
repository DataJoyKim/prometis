package com.prometis.appbuilder.app.workflow.merge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 병합(MERGE) 노드 하나의 결합 설정. Input 1 은 노드의 IN 메시지, Input 2 는 input2MessageId, 결과는 노드의 OUT 메시지다.
 *
 * @param strategy        결합 전략. 결합 방식이 쓰지 않으면(ALL_COMBINATIONS) null
 * @param multipleMatches 필드 일치 방식에서만. 아니면 null
 * @param matchFields     필드 일치 방식에서만. 모든 조건을 AND 로 본다
 */
public record MergeSettings(
        String input2MessageId,
        MergeMode mode,
        MergeStrategy strategy,
        MergeMultipleMatches multipleMatches,
        List<MatchField> matchFields
) {
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Input 1 필드 = Input 2 필드 */
    public record MatchField(String input1Field, String input2Field) {
        public boolean isBlank() {
            return isBlankText(input1Field) || isBlankText(input2Field);
        }
    }

    public MergeSettings {
        matchFields = matchFields == null ? List.of() : List.copyOf(matchFields);
    }

    /**
     * 화면에서 온 값을 저장할 모양으로 정리한다: 결합 방식이 쓰지 않는 값은 비우고, 비어 있는 값은 기본값으로 채운다.
     * 값 자체가 틀렸는지는 {@link #violation()} 이 본다.
     */
    public MergeSettings normalized() {
        MergeMode resolvedMode = mode == null ? MergeMode.MATCHING_FIELDS : mode;
        List<MergeStrategy> allowed = resolvedMode.allowedStrategies();
        MergeStrategy resolvedStrategy = allowed.isEmpty() ? null : (strategy == null ? allowed.get(0) : strategy);
        boolean matching = MergeMode.MATCHING_FIELDS.equals(resolvedMode);

        List<MatchField> fields = new ArrayList<>();
        if(matching) {
            for(MatchField field : matchFields) {
                if(field == null) {
                    continue;
                }
                fields.add(new MatchField(trim(field.input1Field()), trim(field.input2Field())));
            }
        }

        return new MergeSettings(
                trim(input2MessageId),
                resolvedMode,
                resolvedStrategy,
                matching ? (multipleMatches == null ? MergeMultipleMatches.ALL : multipleMatches) : null,
                fields);
    }

    /**
     * 실행할 수 없는 설정이면 그 이유, 괜찮으면 null. 저장(콘솔), DSL 검증, 실행에서 같이 쓴다.
     */
    public String violation() {
        if(isBlankText(input2MessageId)) {
            return "Input 2 메시지를 고르세요.";
        }
        if(mode == null) {
            return "결합 방식을 고르세요.";
        }
        List<MergeStrategy> allowed = mode.allowedStrategies();
        if(allowed.isEmpty() ? strategy != null : !allowed.contains(strategy)) {
            return mode + " 방식에서는 결합 전략 " + strategy + " 을(를) 쓸 수 없습니다. 쓸 수 있는 값: " + allowed;
        }
        if(MergeMode.MATCHING_FIELDS.equals(mode)) {
            if(matchFields.isEmpty()) {
                return "일치시킬 필드를 하나 이상 지정하세요.";
            }
            for(int i = 0; i < matchFields.size(); i++) {
                if(matchFields.get(i).isBlank()) {
                    return (i + 1) + "번째 일치 조건의 Input 1 / Input 2 필드를 모두 입력하세요.";
                }
            }
            if(multipleMatches == null) {
                return "여러 건 매칭 처리를 고르세요.";
            }
        }
        return null;
    }

    /**
     * 콘솔 요청의 병합 설정 {input2MessageId, mode, combineStrategy, multipleMatches, matchFields:[{input1Field, input2Field}]}.
     * 정리(normalized)까지 해서 돌려준다. 값의 형식이 틀리면 IllegalArgumentException
     */
    @SuppressWarnings("unchecked")
    public static MergeSettings fromRequest(Map<String, ?> param) {
        Object fields = param.get("matchFields");
        if(fields != null && !(fields instanceof List)) {
            throw new IllegalArgumentException("일치 조건 형식이 올바르지 않습니다.");
        }
        for(Object field : (fields == null ? List.of() : (List<Object>) fields)) {
            if(field != null && !(field instanceof Map)) {
                throw new IllegalArgumentException("일치 조건 형식이 올바르지 않습니다.");
            }
        }
        return new MergeSettings(
                textOf(param.get("input2MessageId")),
                MergeMode.of(param.get("mode")),
                MergeStrategy.of(param.get("combineStrategy")),
                MergeMultipleMatches.of(param.get("multipleMatches")),
                matchFieldsOf((List<Map<String, ?>>) fields)
        ).normalized();
    }

    // ---- 일치 조건 목록 <-> 문자열 컬럼(JSON) ----

    public static String matchFieldsToJson(List<MatchField> fields) {
        List<Map<String, String>> rows = new ArrayList<>();
        for(MatchField field : (fields == null ? List.<MatchField>of() : fields)) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("input1Field", field.input1Field());
            row.put("input2Field", field.input2Field());
            rows.add(row);
        }
        try {
            return JSON.writeValueAsString(rows);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<MatchField> matchFieldsFromJson(String json) {
        if(isBlankText(json)) {
            return List.of();
        }
        try {
            List<Map<String, Object>> rows = JSON.readValue(json, new TypeReference<>() {});
            return matchFieldsOf(rows);
        }
        catch (JsonProcessingException e) {
            throw new IllegalArgumentException("일치 조건 형식이 올바르지 않습니다. " + e.getOriginalMessage());
        }
    }

    /** [{input1Field, input2Field}] (화면 요청, DSL) */
    public static List<MatchField> matchFieldsOf(List<? extends Map<String, ?>> rows) {
        List<MatchField> fields = new ArrayList<>();
        for(Map<String, ?> row : (rows == null ? List.<Map<String, ?>>of() : rows)) {
            if(row == null) {
                continue;
            }
            fields.add(new MatchField(textOf(row.get("input1Field")), textOf(row.get("input2Field"))));
        }
        return fields;
    }

    private static String textOf(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static boolean isBlankText(String value) {
        return value == null || value.isBlank();
    }
}
