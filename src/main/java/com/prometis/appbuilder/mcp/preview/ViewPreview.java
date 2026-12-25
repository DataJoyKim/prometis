package com.prometis.appbuilder.mcp.preview;

import com.prometis.appbuilder.app.view.code.ObjectType;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 미리보기 하나 (McpViewPreview 를 읽은 값).
 *
 * @param draft     미리보기 내용
 * @param expiresAt 이 시각까지 유효하다
 */
public record ViewPreview(Draft draft, LocalDateTime expiresAt) {
    /**
     * @param definition        VIEW_BUILDER: 런타임 화면이 받는 정의 {viewObject, viewObjectContent, viewActions, codeMap}
     * @param source            FILE: page.html
     * @param workflowResponses 화면이 워크플로우를 부르면 대신 돌려줄 응답 {workflowCode: {메시지ID: 행 배열}}
     */
    public record Draft(String applicationId, String objectCode, ObjectType type, Map<String, Object> definition, String source,
                        Map<String, Object> workflowResponses) {
    }
}
