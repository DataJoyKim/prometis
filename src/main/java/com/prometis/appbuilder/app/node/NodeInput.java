package com.prometis.appbuilder.app.node;

import com.prometis.appbuilder.app.node.code.MessageType;

import java.util.List;
import java.util.Map;

/**
 * 노드에 넘기는 입력.
 *
 * @param rows        IN 이 메시지선택(SELECT)이면 그 메시지의 행, 메시지없음(NONE)이면 빈 목록
 * @param messages    IN 이 모든메시지(ALL)일 때만: 메시지 저장소 전체 {메시지ID: 행 목록}의 사본. 아니면 null
 * @param outType     OUT 메시지 유형. 모든메시지(ALL)면 결과를 {메시지ID: 행 목록} 으로 돌려줘야 한다 (NodeResult.messages)
 */
public record NodeInput(List<Map<String, Object>> rows, Map<String, List<Map<String, Object>>> messages, MessageType outType) {

    public boolean isAllMessages() {
        return messages != null;
    }
}
