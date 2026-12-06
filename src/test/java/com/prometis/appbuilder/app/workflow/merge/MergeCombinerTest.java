package com.prometis.appbuilder.app.workflow.merge;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 병합(MERGE) 노드의 결합 로직. 예시는 PRD(docs/prd/prd-merge-node.md) 3장의 것을 그대로 쓴다.
 */
class MergeCombinerTest {
    private static final int MAX = 100000;

    // ---- PRD 3.1 예시 ----
    private static List<Map<String, Object>> employees() {
        return rows(row("empNo", "1001", "name", "홍길동"), row("empNo", "1002", "name", "김철수"), row("empNo", "1003", "name", "이영희"));
    }

    private static List<Map<String, Object>> depts() {
        return rows(row("empNo", "1001", "dept", "인사팀"), row("empNo", "1002", "dept", "개발팀"), row("empNo", "1004", "dept", "사업팀"));
    }

    @Test
    void matchingOnly() {
        assertEquals(rows(
                row("empNo", "1001", "name", "홍길동", "dept", "인사팀"),
                row("empNo", "1002", "name", "김철수", "dept", "개발팀")
        ), combine(matching(MergeStrategy.MATCHING_ONLY), employees(), depts()));
    }

    @Test
    void keepInput1() {
        assertEquals(rows(
                row("empNo", "1001", "name", "홍길동", "dept", "인사팀"),
                row("empNo", "1002", "name", "김철수", "dept", "개발팀"),
                row("empNo", "1003", "name", "이영희", "dept", null)
        ), combine(matching(MergeStrategy.KEEP_INPUT1), employees(), depts()));
    }

    @Test
    void keepInput2() {
        assertEquals(rows(
                row("empNo", "1001", "name", "홍길동", "dept", "인사팀"),
                row("empNo", "1002", "name", "김철수", "dept", "개발팀"),
                row("empNo", "1004", "name", null, "dept", "사업팀")
        ), combine(matching(MergeStrategy.KEEP_INPUT2), employees(), depts()));
    }

    @Test
    void allRecords() {
        assertEquals(rows(
                row("empNo", "1001", "name", "홍길동", "dept", "인사팀"),
                row("empNo", "1002", "name", "김철수", "dept", "개발팀"),
                row("empNo", "1003", "name", "이영희", "dept", null),
                row("empNo", "1004", "name", null, "dept", "사업팀")
        ), combine(matching(MergeStrategy.ALL_RECORDS), employees(), depts()));
    }

    @Test
    void nonMatchingOnly() {
        assertEquals(rows(
                row("empNo", "1003", "name", "이영희", "dept", null),
                row("empNo", "1004", "name", null, "dept", "사업팀")
        ), combine(matching(MergeStrategy.NON_MATCHING_ONLY), employees(), depts()));
    }

    @Test
    void resultKeepsFieldOrderInput1First() {
        Map<String, Object> first = combine(matching(MergeStrategy.KEEP_INPUT2), employees(), depts()).get(2);
        assertEquals(List.of("empNo", "name", "dept"), new ArrayList<>(first.keySet()));
    }

    // ---- PRD 3.2 여러 건 매칭 ----

    @Test
    void multipleMatchesAllAndFirst() {
        List<Map<String, Object>> customers = rows(row("customerId", "101", "name", "홍길동"));
        List<Map<String, Object>> orders = rows(row("customerId", "101", "orderNo", "O001"), row("customerId", "101", "orderNo", "O002"));

        MergeSettings all = settings(MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL, field("customerId", "customerId"));
        assertEquals(rows(
                row("customerId", "101", "name", "홍길동", "orderNo", "O001"),
                row("customerId", "101", "name", "홍길동", "orderNo", "O002")
        ), combine(all, customers, orders));

        MergeSettings first = settings(MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.FIRST, field("customerId", "customerId"));
        assertEquals(rows(row("customerId", "101", "name", "홍길동", "orderNo", "O001")), combine(first, customers, orders));
    }

    @Test
    void firstAppliesToInput1SideForKeepInput2() {
        List<Map<String, Object>> input1 = rows(row("k", 1, "a", "x"), row("k", 1, "a", "y"));
        List<Map<String, Object>> input2 = rows(row("k", 1, "b", "z"));
        MergeSettings first = settings(MergeMode.MATCHING_FIELDS, MergeStrategy.KEEP_INPUT2, MergeMultipleMatches.FIRST, field("k", "k"));
        assertEquals(rows(row("k", 1, "a", "x", "b", "z")), combine(first, input1, input2));
    }

    // ---- 여러 일치 조건 / 이름이 다른 필드 ----

    @Test
    void multipleFieldsAreAnded() {
        List<Map<String, Object>> input1 = rows(row("empNo", "1", "companyCode", "A", "name", "홍"), row("empNo", "1", "companyCode", "B", "name", "김"));
        List<Map<String, Object>> input2 = rows(row("employeeNo", "1", "companyCode", "B", "dept", "개발"));
        MergeSettings settings = settings(MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL,
                field("empNo", "employeeNo"), field("companyCode", "companyCode"));

        // 이름이 같은 일치 필드(companyCode)는 한 번만, 이름이 다른 일치 필드(employeeNo)는 다른 필드라 그대로 둔다
        assertEquals(rows(row("empNo", "1", "companyCode", "B", "name", "김", "employeeNo", "1", "dept", "개발")),
                combine(settings, input1, input2));
    }

    @Test
    void noMatches() {
        List<Map<String, Object>> input2 = rows(row("empNo", "9999", "dept", "없음"));
        assertEquals(List.of(), combine(matching(MergeStrategy.MATCHING_ONLY), employees(), input2));
        assertEquals(3, combine(matching(MergeStrategy.KEEP_INPUT1), employees(), input2).size());
    }

    // ---- 값 비교 (PRD 6.1) ----

    @Test
    void stringAndNumberAreNotEqual() {
        List<Map<String, Object>> input1 = rows(row("id", "1001", "a", 1));
        List<Map<String, Object>> input2 = rows(row("id", 1001, "b", 2));
        assertEquals(List.of(), combine(settings(MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL, field("id", "id")), input1, input2));
    }

    @Test
    void numbersCompareByValueAcrossTypes() {
        List<Map<String, Object>> input1 = rows(row("id", 1001, "a", 1), row("id", new BigDecimal("2.50"), "a", 2));
        List<Map<String, Object>> input2 = rows(row("id", 1001L, "b", 1), row("id", 2.5d, "b", 2));
        assertEquals(2, combine(settings(MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL, field("id", "id")), input1, input2).size());
    }

    @Test
    void nullOrMissingFieldNeverMatches() {
        Map<String, Object> nullId = new LinkedHashMap<>();
        nullId.put("id", null);
        nullId.put("a", "x");
        List<Map<String, Object>> input1 = rows(nullId, row("a", "missing"));
        Map<String, Object> nullId2 = new LinkedHashMap<>();
        nullId2.put("id", null);
        nullId2.put("b", "y");
        List<Map<String, Object>> input2 = rows(nullId2);

        MergeSettings settings = settings(MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL, field("id", "id"));
        assertEquals(List.of(), combine(settings, input1, input2));

        // 모두 일치하지 않는 행이라 NON_MATCHING_ONLY 에는 전부 나온다
        MergeSettings nonMatching = settings(MergeMode.MATCHING_FIELDS, MergeStrategy.NON_MATCHING_ONLY, MergeMultipleMatches.ALL, field("id", "id"));
        assertEquals(3, combine(nonMatching, input1, input2).size());
    }

    // ---- 필드 충돌 (PRD 6.2) ----

    @Test
    void conflictingFieldsAreKeptWithPrefix() {
        List<Map<String, Object>> input1 = rows(row("id", 1001, "name", "홍길동"));
        List<Map<String, Object>> input2 = rows(row("id", 1001, "name", "인사팀"));
        assertEquals(rows(row("id", 1001, "name", "홍길동", "input2_name", "인사팀")),
                combine(settings(MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL, field("id", "id")), input1, input2));
    }

    @Test
    void prefixedNameDoesNotOverwriteExistingField() {
        List<Map<String, Object>> input1 = rows(row("name", "a", "input2_name", "already"));
        List<Map<String, Object>> input2 = rows(row("name", "b"));
        Map<String, Object> merged = combine(settings(MergeMode.POSITION, MergeStrategy.KEEP_INPUT1, null), input1, input2).get(0);
        assertEquals("a", merged.get("name"));
        assertEquals("already", merged.get("input2_name"));
        assertEquals("b", merged.get("input2_name_2"));
    }

    // ---- PRD 3.3 위치 ----

    @Test
    void positionSameSize() {
        List<Map<String, Object>> input1 = rows(row("name", "홍길동"), row("name", "김철수"), row("name", "이영희"));
        List<Map<String, Object>> input2 = rows(row("score", 90), row("score", 85), row("score", 95));
        assertEquals(rows(row("name", "홍길동", "score", 90), row("name", "김철수", "score", 85), row("name", "이영희", "score", 95)),
                combine(settings(MergeMode.POSITION, MergeStrategy.KEEP_INPUT1, null), input1, input2));
    }

    @Test
    void positionDifferentSizes() {
        List<Map<String, Object>> input1 = rows(row("name", "a"), row("name", "b"), row("name", "c"));
        List<Map<String, Object>> input2 = rows(row("score", 1));

        assertEquals(rows(row("name", "a", "score", 1), row("name", "b", "score", null), row("name", "c", "score", null)),
                combine(settings(MergeMode.POSITION, MergeStrategy.KEEP_INPUT1, null), input1, input2));
        assertEquals(rows(row("name", "a", "score", 1)),
                combine(settings(MergeMode.POSITION, MergeStrategy.KEEP_INPUT2, null), input1, input2));
        assertEquals(rows(row("score", 1)),
                combine(settings(MergeMode.POSITION, MergeStrategy.KEEP_INPUT2, null), List.of(), input2));
    }

    // ---- PRD 3.4 모든 조합 ----

    @Test
    void allCombinations() {
        List<Map<String, Object>> products = rows(row("product", "노트북"), row("product", "모니터"));
        List<Map<String, Object>> colors = rows(row("color", "검정"), row("color", "흰색"), row("color", "은색"));
        List<Map<String, Object>> result = combine(settings(MergeMode.ALL_COMBINATIONS, null, null), products, colors);

        assertEquals(6, result.size());
        assertEquals(row("product", "노트북", "color", "검정"), result.get(0));
        assertEquals(row("product", "모니터", "color", "은색"), result.get(5));
        assertEquals(List.of(), combine(settings(MergeMode.ALL_COMBINATIONS, null, null), products, List.of()));
    }

    @Test
    void allCombinationsCheckedBeforeBuilding() {
        List<Map<String, Object>> many = new ArrayList<>();
        for(int i = 0; i < 1000; i++) {
            many.add(row("i", i));
        }
        MergeCombiner.TooManyRowsException error = assertThrows(MergeCombiner.TooManyRowsException.class,
                () -> MergeCombiner.combine(settings(MergeMode.ALL_COMBINATIONS, null, null), many, many, 999_999));
        assertEquals(1_000_000L, error.getRows());
        // int 곱으로 계산하면 넘치는 건수도 long 으로 정확히 센다
        assertEquals((long) Integer.MAX_VALUE * Integer.MAX_VALUE, MergeCombiner.combinationCount(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertEquals(10_000_000_000L, MergeCombiner.combinationCount(100_000, 100_000));
    }

    @Test
    void maxRowsAppliesToMatchingToo() {
        assertThrows(MergeCombiner.TooManyRowsException.class,
                () -> MergeCombiner.combine(matching(MergeStrategy.ALL_RECORDS), employees(), depts(), 3));
    }

    // ---- 빈 데이터 (PRD 6.3) ----

    @Test
    void emptyAndNullInputs() {
        assertEquals(List.of(), combine(matching(MergeStrategy.ALL_RECORDS), null, null));
        assertEquals(List.of(), combine(matching(MergeStrategy.MATCHING_ONLY), employees(), null));
        assertEquals(3, combine(matching(MergeStrategy.KEEP_INPUT1), employees(), List.of()).size());
        assertEquals(rows(row("empNo", "1001", "name", "홍길동"), row("empNo", "1002", "name", "김철수"), row("empNo", "1003", "name", "이영희")),
                combine(matching(MergeStrategy.ALL_RECORDS), employees(), null));

        List<Map<String, Object>> withNullRow = new ArrayList<>();
        withNullRow.add(null);
        assertEquals(1, combine(settings(MergeMode.POSITION, MergeStrategy.KEEP_INPUT1, null), withNullRow, null).size());
    }

    @Test
    void inputRowsAreNotModified() {
        List<Map<String, Object>> input1 = employees();
        List<Map<String, Object>> input2 = depts();
        List<Map<String, Object>> result = combine(matching(MergeStrategy.ALL_RECORDS), input1, input2);
        result.get(0).put("name", "changed");
        assertEquals(employees(), input1);
        assertEquals(depts(), input2);
    }

    // ---- 설정 검증 ----

    @Test
    void settingsViolation() {
        assertNull(matching(MergeStrategy.MATCHING_ONLY).violation());
        assertNotNull(new MergeSettings("", MergeMode.ALL_COMBINATIONS, null, null, List.of()).violation(), "Input 2 없음");
        assertNotNull(new MergeSettings("in2", MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL, List.of()).violation(), "일치 조건 없음");
        assertNotNull(new MergeSettings("in2", MergeMode.MATCHING_FIELDS, MergeStrategy.MATCHING_ONLY, MergeMultipleMatches.ALL,
                List.of(new MergeSettings.MatchField("a", " "))).violation(), "빈 필드");
        assertNotNull(new MergeSettings("in2", MergeMode.POSITION, MergeStrategy.MATCHING_ONLY, null, List.of()).violation(), "위치 방식에 맞지 않는 전략");
        assertNotNull(new MergeSettings("in2", MergeMode.ALL_COMBINATIONS, MergeStrategy.KEEP_INPUT1, null, List.of()).violation(), "모든 조합은 전략이 없다");

        MergeSettings normalized = new MergeSettings(" in2 ", MergeMode.POSITION, null, MergeMultipleMatches.FIRST,
                List.of(new MergeSettings.MatchField("a", "b"))).normalized();
        assertEquals("in2", normalized.input2MessageId());
        assertEquals(MergeStrategy.KEEP_INPUT1, normalized.strategy());
        assertNull(normalized.multipleMatches());
        assertEquals(List.of(), normalized.matchFields());
        assertNull(normalized.violation());
    }

    @Test
    void matchFieldsJsonRoundTrip() {
        List<MergeSettings.MatchField> fields = List.of(new MergeSettings.MatchField("empNo", "employeeNo"), new MergeSettings.MatchField("c", "c"));
        assertEquals(fields, MergeSettings.matchFieldsFromJson(MergeSettings.matchFieldsToJson(fields)));
        assertEquals(List.of(), MergeSettings.matchFieldsFromJson(null));
    }

    // ================= helpers =================

    private static List<Map<String, Object>> combine(MergeSettings settings, List<Map<String, Object>> input1, List<Map<String, Object>> input2) {
        return MergeCombiner.combine(settings, input1, input2, MAX);
    }

    private static MergeSettings matching(MergeStrategy strategy) {
        return settings(MergeMode.MATCHING_FIELDS, strategy, MergeMultipleMatches.ALL, field("empNo", "empNo"));
    }

    private static MergeSettings settings(MergeMode mode, MergeStrategy strategy, MergeMultipleMatches multiple, MergeSettings.MatchField... fields) {
        return new MergeSettings("input2", mode, strategy, multiple, List.of(fields));
    }

    private static MergeSettings.MatchField field(String input1, String input2) {
        return new MergeSettings.MatchField(input1, input2);
    }

    @SafeVarargs
    private static List<Map<String, Object>> rows(Map<String, Object>... rows) {
        return new ArrayList<>(Arrays.asList(rows));
    }

    private static Map<String, Object> row(Object... keyValues) {
        Map<String, Object> row = new LinkedHashMap<>();
        for(int i = 0; i < keyValues.length; i += 2) {
            row.put((String) keyValues[i], keyValues[i + 1]);
        }
        return row;
    }
}
