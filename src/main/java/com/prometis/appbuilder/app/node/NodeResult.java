package com.prometis.appbuilder.app.node;

import com.prometis.appbuilder.app.node.code.ResultType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Map;

@Getter @AllArgsConstructor @Builder
public class NodeResult {
    private ResultType resultType;
    private List<Map<String, Object>> results;
    // OUT 이 모든메시지(ALL)일 때 결과: {메시지ID: 행 목록}. 메시지 저장소에 키마다 담는다
    private Map<String, List<Map<String, Object>>> messages;
    // 실패했을 때의 이유 (노드 실행 로그에 남긴다). 비어 있으면 결과 행의 message 값을 찾아 쓴다
    private String message;
}
