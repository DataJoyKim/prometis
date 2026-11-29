package com.prometis.appbuilder.app.workflow.log;

/**
 * 노드 실행 로그의 결과.
 *   SUCCESS : 노드가 성공했다
 *   FAILURE : 노드가 실패를 돌려줬거나 실행 중 예외가 났다 (errorMessage 에 이유)
 *   STOPPED : 흐름을 멈췄다 (에러메시지 노드, 또는 반복/워크플로우 실행 안쪽에서 흐름이 멈춤)
 */
public enum NodeExecutionResult {
    SUCCESS, FAILURE, STOPPED
}
