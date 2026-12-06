package com.prometis.appbuilder.app.workflow.merge;

import java.util.List;

/**
 * 병합(MERGE) 노드의 결합 방식.
 *
 * MATCHING_FIELDS  : 지정한 필드 값이 같은 행끼리 결합한다 (SQL JOIN). 결합 전략과 여러 건 매칭 처리를 고른다
 * POSITION         : 같은 순서(index)의 행끼리 결합한다. 건수가 다르면 남길 쪽(KEEP_INPUT1/KEEP_INPUT2)을 고른다
 * ALL_COMBINATIONS : 모든 행의 조합을 만든다 (SQL CROSS JOIN). 결과 건수 = Input 1 건수 × Input 2 건수
 */
public enum MergeMode {
    MATCHING_FIELDS, POSITION, ALL_COMBINATIONS;

    /** 이 방식에서 고를 수 있는 결합 전략. 첫 번째가 기본값이고, 비어 있으면 전략을 쓰지 않는다 */
    public List<MergeStrategy> allowedStrategies() {
        return switch (this) {
            case MATCHING_FIELDS -> List.of(MergeStrategy.MATCHING_ONLY, MergeStrategy.NON_MATCHING_ONLY,
                    MergeStrategy.ALL_RECORDS, MergeStrategy.KEEP_INPUT1, MergeStrategy.KEEP_INPUT2);
            case POSITION -> List.of(MergeStrategy.KEEP_INPUT1, MergeStrategy.KEEP_INPUT2);
            case ALL_COMBINATIONS -> List.of();
        };
    }

    /** 화면/DSL 에서 온 값. 비어 있으면 null, 알 수 없는 값이면 IllegalArgumentException */
    public static MergeMode of(Object value) {
        return MergeEnums.parse(MergeMode.class, value, "결합 방식");
    }
}
