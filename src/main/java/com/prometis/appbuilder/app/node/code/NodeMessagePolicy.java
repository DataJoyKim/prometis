package com.prometis.appbuilder.app.node.code;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 노드 종류(FunctionType)별로 쓸 수 있는 IN/OUT 메시지 유형. 목록의 첫 번째가 기본값이다.
 * 빌더 화면(workflow-builder.html 의 MESSAGE_POLICY)과 같은 규칙이어야 한다.
 *
 *   SQL, 엔티티, REST 클라이언트, 알림, 파일, 플러그인 : IN 메시지선택 / OUT 메시지선택
 *   조건분기, 에러메시지                              : IN 메시지선택 / OUT 메시지없음
 *   메시지 처리, 코드                                 : IN, OUT 모두 메시지선택 / 메시지없음 / 모든메시지
 *   워크플로우 실행                                   : IN 모든메시지 / OUT 모든메시지 (저장소를 통째로 넘기고 받는다)
 *   반복(LOOP)                                        : IN 메시지선택(반복할 행) / OUT 메시지선택(반복마다 지금 행 하나를 담을 메시지)
 *   병합(MERGE)                                       : IN 메시지선택(Input 1, Input 2 는 병합 설정) / OUT 메시지선택(결합 결과)
 */
public final class NodeMessagePolicy {
    private static final List<MessageType> SELECT_ONLY = List.of(MessageType.SELECT);
    private static final List<MessageType> NONE_ONLY = List.of(MessageType.NONE);
    private static final List<MessageType> ALL_ONLY = List.of(MessageType.ALL);
    private static final List<MessageType> ANY = List.of(MessageType.SELECT, MessageType.NONE, MessageType.ALL);

    private static final Map<FunctionType, List<MessageType>> IN = new EnumMap<>(FunctionType.class);
    private static final Map<FunctionType, List<MessageType>> OUT = new EnumMap<>(FunctionType.class);

    static {
        for(FunctionType type : FunctionType.values()) {
            IN.put(type, SELECT_ONLY);
            OUT.put(type, SELECT_ONLY);
        }
        OUT.put(FunctionType.CONDITION, NONE_ONLY);
        OUT.put(FunctionType.ERROR_MESSAGE, NONE_ONLY);
        IN.put(FunctionType.MESSAGE_PROCESSOR, ANY);
        OUT.put(FunctionType.MESSAGE_PROCESSOR, ANY);
        IN.put(FunctionType.CODE, ANY);
        OUT.put(FunctionType.CODE, ANY);
        IN.put(FunctionType.WORKFLOW, ALL_ONLY);
        OUT.put(FunctionType.WORKFLOW, ALL_ONLY);
    }

    private NodeMessagePolicy() {
    }

    public static List<MessageType> allowedIn(FunctionType functionType) {
        return functionType == null ? SELECT_ONLY : IN.get(functionType);
    }

    public static List<MessageType> allowedOut(FunctionType functionType) {
        return functionType == null ? SELECT_ONLY : OUT.get(functionType);
    }

    /**
     * 저장된 유형이 없거나(이 기능 이전에 저장된 노드) 쓸 수 없는 유형이면 기본값.
     */
    public static MessageType resolveIn(FunctionType functionType, MessageType type) {
        List<MessageType> allowed = allowedIn(functionType);
        return type != null && allowed.contains(type) ? type : allowed.get(0);
    }

    public static MessageType resolveOut(FunctionType functionType, MessageType type) {
        List<MessageType> allowed = allowedOut(functionType);
        return type != null && allowed.contains(type) ? type : allowed.get(0);
    }
}
