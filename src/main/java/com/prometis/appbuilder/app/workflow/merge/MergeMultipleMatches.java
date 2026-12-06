package com.prometis.appbuilder.app.workflow.merge;

/**
 * 필드 일치(MATCHING_FIELDS) 방식에서 한 행이 반대쪽의 여러 행과 일치할 때.
 *
 * ALL   : 일치하는 행마다 하나씩 결합한다 (기본값)
 * FIRST : 반대쪽에서 처음 일치한 행 하나와만 결합한다
 */
public enum MergeMultipleMatches {
    ALL, FIRST;

    public static MergeMultipleMatches of(Object value) {
        return MergeEnums.parse(MergeMultipleMatches.class, value, "여러 건 매칭 처리");
    }
}
