package com.prometis.appbuilder.app.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Map;

@Getter @AllArgsConstructor @Builder
public class MessageProcessorRequest {
    private List<Map<String, Object>> contents;
    // 모든메시지(ALL) IN: 행 목록 대신 메시지 저장소 전체 {메시지ID: 행 목록}을 스크립트의 params 로 넘긴다. 있으면 contents 대신 쓴다
    private Map<String, List<Map<String, Object>>> messages;
}
