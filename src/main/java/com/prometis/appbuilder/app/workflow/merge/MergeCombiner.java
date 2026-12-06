package com.prometis.appbuilder.app.workflow.merge;

import java.math.BigDecimal;
import java.util.*;

/**
 * 병합(MERGE) 노드의 결합 로직. 메시지 저장소나 DB 를 모르는 순수 함수다.
 * Input 1 / Input 2 는 각 메시지의 행 목록이고, 결과는 OUT 메시지에 담을 새 행 목록이다 (입력 행은 고치지 않는다).
 *
 * <h3>결과 행의 필드</h3>
 * <ul>
 *   <li>Input 1 의 필드를 먼저, Input 2 의 필드를 뒤에 둔다. 한쪽 행이 없으면(일치하지 않은 행) 그쪽 필드는 null 로 채운다.
 *       필드 목록은 그 입력의 모든 행에 나온 필드를 합친 것이라, 결과 행은 늘 같은 필드를 가진다.</li>
 *   <li>이름이 같은 필드끼리 일치시킨 조건(empNo = empNo)은 결과에 한 번만 둔다. Input 1 행이 없으면 Input 2 의 값을 쓴다.</li>
 *   <li>그 밖에 양쪽에 같은 이름의 필드가 있으면 Input 2 쪽을 {@code input2_필드명} 으로 바꿔 담는다 (한쪽 값을 덮어쓰지 않는다).</li>
 * </ul>
 *
 * <h3>값 비교 (필드 일치)</h3>
 * 타입까지 같아야 같은 값이다. 문자열 "1001" 과 숫자 1001 은 다르다. 숫자끼리는 타입(Integer/Long/BigDecimal 등)과 관계없이 값으로 비교한다.
 * null 이거나 필드가 없는 행은 어떤 행과도 일치하지 않는다 (SQL 과 같다).
 */
public final class MergeCombiner {
    /** 다른 필드와 이름이 겹친 Input 2 필드에 붙이는 접두사 */
    public static final String INPUT2_PREFIX = "input2_";

    private MergeCombiner() {
    }

    /** 결과 행이 maxRows 를 넘는다 */
    public static class TooManyRowsException extends RuntimeException {
        private final long rows;

        TooManyRowsException(long rows, int maxRows) {
            super("병합 결과가 최대 " + maxRows + "행을 넘습니다. [" + (rows < 0 ? "계산 불가" : rows + "행 이상") + "]");
            this.rows = rows;
        }

        public long getRows() {
            return rows;
        }
    }

    /**
     * @param settings {@link MergeSettings#violation()} 이 null 인 설정
     * @param maxRows  결과 행 수 한도. 넘으면 {@link TooManyRowsException}
     */
    public static List<Map<String, Object>> combine(
            MergeSettings settings,
            List<Map<String, Object>> input1,
            List<Map<String, Object>> input2,
            int maxRows
    ) {
        List<Map<String, Object>> rows1 = rowsOf(input1);
        List<Map<String, Object>> rows2 = rowsOf(input2);
        Columns columns = Columns.of(rows1, rows2, settings);
        Output output = new Output(columns, maxRows);

        switch (settings.mode()) {
            case MATCHING_FIELDS -> matchingFields(settings, rows1, rows2, output);
            case POSITION -> position(settings.strategy(), rows1, rows2, output);
            case ALL_COMBINATIONS -> allCombinations(rows1, rows2, output, maxRows);
        }
        return output.rows;
    }

    /** All Possible Combinations 의 결과 행 수. 넘치면 Long.MAX_VALUE */
    public static long combinationCount(int input1Rows, int input2Rows) {
        try {
            return Math.multiplyExact((long) input1Rows, (long) input2Rows);
        }
        catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }

    // ================= 방식별 =================

    private static void matchingFields(MergeSettings settings, List<Map<String, Object>> rows1, List<Map<String, Object>> rows2, Output output) {
        List<MergeSettings.MatchField> fields = settings.matchFields();
        boolean first = MergeMultipleMatches.FIRST.equals(settings.multipleMatches());

        List<Key> keys1 = keysOf(rows1, fields, true);
        List<Key> keys2 = keysOf(rows2, fields, false);
        Map<Key, List<Integer>> index1 = indexOf(keys1);
        Map<Key, List<Integer>> index2 = indexOf(keys2);

        switch (settings.strategy()) {
            case MATCHING_ONLY -> {
                for(int i = 0; i < rows1.size(); i++) {
                    for(int j : matchesOf(keys1.get(i), index2, first)) {
                        output.add(rows1.get(i), rows2.get(j));
                    }
                }
            }
            case KEEP_INPUT1, ALL_RECORDS -> {
                for(int i = 0; i < rows1.size(); i++) {
                    List<Integer> matches = matchesOf(keys1.get(i), index2, first);
                    if(matches.isEmpty()) {
                        output.add(rows1.get(i), null);
                    }
                    for(int j : matches) {
                        output.add(rows1.get(i), rows2.get(j));
                    }
                }
                if(MergeStrategy.ALL_RECORDS.equals(settings.strategy())) {
                    for(int j = 0; j < rows2.size(); j++) {
                        if(!hasMatch(keys2.get(j), index1)) {
                            output.add(null, rows2.get(j));
                        }
                    }
                }
            }
            case KEEP_INPUT2 -> {
                for(int j = 0; j < rows2.size(); j++) {
                    List<Integer> matches = matchesOf(keys2.get(j), index1, first);
                    if(matches.isEmpty()) {
                        output.add(null, rows2.get(j));
                    }
                    for(int i : matches) {
                        output.add(rows1.get(i), rows2.get(j));
                    }
                }
            }
            case NON_MATCHING_ONLY -> {
                for(int i = 0; i < rows1.size(); i++) {
                    if(!hasMatch(keys1.get(i), index2)) {
                        output.add(rows1.get(i), null);
                    }
                }
                for(int j = 0; j < rows2.size(); j++) {
                    if(!hasMatch(keys2.get(j), index1)) {
                        output.add(null, rows2.get(j));
                    }
                }
            }
        }
    }

    private static void position(MergeStrategy strategy, List<Map<String, Object>> rows1, List<Map<String, Object>> rows2, Output output) {
        boolean keepInput2 = MergeStrategy.KEEP_INPUT2.equals(strategy);
        int size = keepInput2 ? rows2.size() : rows1.size();
        for(int i = 0; i < size; i++) {
            output.add(i < rows1.size() ? rows1.get(i) : null, i < rows2.size() ? rows2.get(i) : null);
        }
    }

    private static void allCombinations(List<Map<String, Object>> rows1, List<Map<String, Object>> rows2, Output output, int maxRows) {
        // 다 만들어 보기 전에 건수부터 본다 (곱이 int 를 넘을 수 있다)
        long count = combinationCount(rows1.size(), rows2.size());
        if(count > maxRows) {
            throw new TooManyRowsException(count == Long.MAX_VALUE ? -1 : count, maxRows);
        }
        for(Map<String, Object> row1 : rows1) {
            for(Map<String, Object> row2 : rows2) {
                output.add(row1, row2);
            }
        }
    }

    // ================= 일치 키 =================

    /** 일치 조건 필드 값들. 하나라도 null(또는 필드 없음)이면 null — 어떤 행과도 일치하지 않는다 */
    private record Key(List<Object> values) {
    }

    private static List<Key> keysOf(List<Map<String, Object>> rows, List<MergeSettings.MatchField> fields, boolean input1) {
        List<Key> keys = new ArrayList<>(rows.size());
        for(Map<String, Object> row : rows) {
            List<Object> values = new ArrayList<>(fields.size());
            for(MergeSettings.MatchField field : fields) {
                Object value = row.get(input1 ? field.input1Field() : field.input2Field());
                if(value == null) {
                    values = null;
                    break;
                }
                values.add(comparable(value));
            }
            keys.add(values == null ? null : new Key(values));
        }
        return keys;
    }

    // 숫자는 타입과 관계없이 값으로 비교한다 (DB 드라이버마다 Integer/Long/BigDecimal 로 다르게 준다). 나머지는 그대로(타입까지) 비교한다
    private static Object comparable(Object value) {
        if(value instanceof Number number) {
            if(value instanceof Double d && (d.isNaN() || d.isInfinite())) {
                return value;
            }
            if(value instanceof Float f && (f.isNaN() || f.isInfinite())) {
                return value;
            }
            try {
                BigDecimal decimal = value instanceof BigDecimal big ? big : new BigDecimal(number.toString());
                return new NumberKey(decimal.signum() == 0 ? BigDecimal.ZERO : decimal.stripTrailingZeros());
            }
            catch (NumberFormatException e) {
                return value;
            }
        }
        return value;
    }

    // 숫자 비교용. 문자열과 섞이지 않도록 따로 감싼다
    private record NumberKey(BigDecimal value) {
    }

    private static Map<Key, List<Integer>> indexOf(List<Key> keys) {
        Map<Key, List<Integer>> index = new HashMap<>();
        for(int i = 0; i < keys.size(); i++) {
            if(keys.get(i) != null) {
                index.computeIfAbsent(keys.get(i), key -> new ArrayList<>()).add(i);
            }
        }
        return index;
    }

    private static List<Integer> matchesOf(Key key, Map<Key, List<Integer>> index, boolean first) {
        if(key == null) {
            return List.of();
        }
        List<Integer> matches = index.getOrDefault(key, List.of());
        return first && matches.size() > 1 ? matches.subList(0, 1) : matches;
    }

    private static boolean hasMatch(Key key, Map<Key, List<Integer>> index) {
        return key != null && index.containsKey(key);
    }

    // ================= 결과 행 =================

    private static List<Map<String, Object>> rowsOf(List<Map<String, Object>> rows) {
        if(rows == null) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for(Map<String, Object> row : rows) {
            result.add(row == null ? Map.of() : row);
        }
        return result;
    }

    /**
     * 결과 행의 필드 구성. input2Targets: Input 2 필드 -> 결과 필드명 (이름이 겹치면 접두사를 붙인 이름).
     * sharedMatchFields: 양쪽 이름이 같은 일치 조건 필드 (결과에 한 번만 둔다).
     */
    private record Columns(List<String> input1Fields, LinkedHashMap<String, String> input2Targets, Set<String> sharedMatchFields) {
        static Columns of(List<Map<String, Object>> rows1, List<Map<String, Object>> rows2, MergeSettings settings) {
            LinkedHashSet<String> fields1 = fieldsOf(rows1);
            LinkedHashSet<String> fields2 = fieldsOf(rows2);

            Set<String> shared = new HashSet<>();
            if(MergeMode.MATCHING_FIELDS.equals(settings.mode())) {
                for(MergeSettings.MatchField field : settings.matchFields()) {
                    if(field.input1Field().equals(field.input2Field())) {
                        shared.add(field.input2Field());
                    }
                }
            }

            Set<String> used = new HashSet<>(fields1);
            LinkedHashMap<String, String> targets = new LinkedHashMap<>();
            for(String field : fields2) {
                if(shared.contains(field)) {
                    targets.put(field, field);
                    continue;
                }
                String target = field;
                if(used.contains(target)) {
                    target = INPUT2_PREFIX + field;
                    int seq = 2;
                    while(used.contains(target) || fields2.contains(target)) {
                        target = INPUT2_PREFIX + field + "_" + seq++;
                    }
                }
                used.add(target);
                targets.put(field, target);
            }
            return new Columns(new ArrayList<>(fields1), targets, shared);
        }

        private static LinkedHashSet<String> fieldsOf(List<Map<String, Object>> rows) {
            LinkedHashSet<String> fields = new LinkedHashSet<>();
            for(Map<String, Object> row : rows) {
                fields.addAll(row.keySet());
            }
            return fields;
        }
    }

    private static final class Output {
        private final Columns columns;
        private final int maxRows;
        private final List<Map<String, Object>> rows = new ArrayList<>();

        private Output(Columns columns, int maxRows) {
            this.columns = columns;
            this.maxRows = maxRows;
        }

        void add(Map<String, Object> row1, Map<String, Object> row2) {
            if(rows.size() >= maxRows) {
                throw new TooManyRowsException(rows.size() + 1L, maxRows);
            }

            Map<String, Object> merged = new LinkedHashMap<>();
            for(String field : columns.input1Fields()) {
                merged.put(field, row1 == null ? null : row1.get(field));
            }
            for(Map.Entry<String, String> target : columns.input2Targets().entrySet()) {
                String field = target.getKey();
                if(columns.sharedMatchFields().contains(field)) {
                    // 일치 조건 필드는 한 번만: Input 1 행이 있으면 그 값(같은 값이다), 없으면 Input 2 의 값
                    if(row1 == null || !merged.containsKey(field)) {
                        merged.put(field, row2 == null ? null : row2.get(field));
                    }
                    continue;
                }
                merged.put(target.getValue(), row2 == null ? null : row2.get(field));
            }
            rows.add(merged);
        }
    }
}
