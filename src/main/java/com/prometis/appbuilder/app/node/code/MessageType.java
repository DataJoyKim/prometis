package com.prometis.appbuilder.app.node.code;

/**
 * 노드가 메시지 저장소에서 읽는(IN) / 쓰는(OUT) 방식.
 *
 * NONE   : IN 은 빈 메시지(행 없음)로 실행하고, OUT 은 결과를 저장소에 담지 않는다.
 * SELECT : 메시지ID 하나(requestMessageId / responseMessageId)의 행 목록을 읽고 쓴다. 예전부터의 방식이다.
 * ALL    : IN 은 메시지 저장소 전체({메시지ID: 행 목록})를 넘기고, OUT 은 결과 객체의 키마다 그 메시지ID 로 저장소에 담는다.
 *
 * 노드 종류마다 쓸 수 있는 유형은 NodeMessagePolicy 가 정한다.
 */
public enum MessageType {
    NONE, SELECT, ALL;

    /**
     * 화면/DSL 에서 온 값. 비어 있으면 null(노드 종류의 기본값), 알 수 없는 값이면 IllegalArgumentException.
     */
    public static MessageType of(Object value) {
        if(value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        String text = String.valueOf(value).trim();
        for(MessageType type : values()) {
            if(type.name().equals(text)) {
                return type;
            }
        }
        throw new IllegalArgumentException("메시지 유형 값이 올바르지 않습니다. [" + text + "]");
    }
}
