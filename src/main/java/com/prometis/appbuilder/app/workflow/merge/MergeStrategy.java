package com.prometis.appbuilder.app.workflow.merge;

/**
 * 병합(MERGE) 노드의 결합 전략 (Combine Strategy).
 *
 * MATCHING_ONLY     : 양쪽에서 일치하는 행만 (INNER JOIN)
 * NON_MATCHING_ONLY : 어느 쪽과도 일치하지 않는 행만 (Input 1 의 것 다음 Input 2 의 것)
 * ALL_RECORDS       : 일치 여부와 관계없이 모든 행 (FULL OUTER JOIN)
 * KEEP_INPUT1       : Input 1 의 모든 행에 Input 2 의 일치하는 행을 붙인다 (LEFT JOIN). 위치 방식에서는 Input 1 건수만큼
 * KEEP_INPUT2       : Input 2 의 모든 행에 Input 1 의 일치하는 행을 붙인다 (RIGHT JOIN). 위치 방식에서는 Input 2 건수만큼
 */
public enum MergeStrategy {
    MATCHING_ONLY, NON_MATCHING_ONLY, ALL_RECORDS, KEEP_INPUT1, KEEP_INPUT2;

    public static MergeStrategy of(Object value) {
        return MergeEnums.parse(MergeStrategy.class, value, "결합 전략");
    }
}
