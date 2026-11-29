package com.prometis.appbuilder.app.node.executor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 스크립트(메시지 처리, 코드 노드)가 돌려준 값을 메시지 행으로 바꾼다.
 *   메시지선택 OUT : 배열이면 그 안의 객체마다 한 행, 객체 하나면 한 행. 그 밖의 값은 버린다
 *   모든메시지 OUT : {메시지ID: 행 배열(또는 객체 하나)} 객체여야 한다. 아니면 null
 */
final class ScriptResults {
    private ScriptResults() {
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> rowsOf(Object resultObj, String seqKey) {
        List<Map<String, Object>> results = new ArrayList<>();
        if(resultObj instanceof List<?> responseArr) {
            for(Object row : responseArr) {
                if(row instanceof Map<?, ?> responseObj) {
                    Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) responseObj);
                    copy.put(seqKey, null);
                    results.add(copy);
                }
            }
        }
        else if(resultObj instanceof Map<?, ?> responseObj) {
            Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) responseObj);
            copy.put(seqKey, null);
            results.add(copy);
        }
        return results;
    }

    static Map<String, List<Map<String, Object>>> messagesOf(Object resultObj, String seqKey) {
        if(!(resultObj instanceof Map<?, ?> resultMap)) {
            return null;
        }

        Map<String, List<Map<String, Object>>> messages = new LinkedHashMap<>();
        resultMap.forEach((key, value) -> {
            if(key != null && !String.valueOf(key).isBlank()) {
                messages.put(String.valueOf(key), rowsOf(value, seqKey));
            }
        });
        return messages;
    }
}
