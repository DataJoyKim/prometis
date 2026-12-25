package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.console.app.deploy.dsl.DslIssue;
import com.prometis.appbuilder.mcp.preview.ViewPreviewService;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class PreviewViewTool implements McpTool {
    private final ViewPreviewService previewService;

    @Override
    public String name() {
        return "preview_view";
    }

    @Override
    public String title() {
        return "화면 미리보기";
    }

    @Override
    public String description() {
        return "초안 DSL(files, 이 애플리케이션 정의에 덮어씀)의 화면을 실제 런타임으로 그리는 미리보기 주소를 만든다. 아무것도 저장하지 않는다. "
                + "주소는 한 번만 열리고 잠시 뒤 사라진다. 사용자에게 주소를 알려 브라우저로 열어 보게 한다. "
                + "화면이 부르는 워크플로우는 실행하지 않고 workflowResponses 의 응답을 돌려준다(없으면 빈 contents). SQL 코드는 빈 목록이다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>(ValidateDslTool.FILE_ARGUMENTS);
        props.put("objectCode", Schemas.string("미리 볼 화면 코드"));
        props.put("workflowResponses", Schemas.jsonObject("화면이 워크플로우를 부를 때 돌려줄 응답 {workflowCode: {메시지ID: [행...]}}. "
                + "예: {\"EMP_LIST\": {\"empList\": [{\"EMP_NO\": \"1001\", \"EMP_NAME\": \"홍길동\"}]}}"));
        return Schemas.object(props, List.of("objectCode"));
    }

    @Override
    public McpScope scope() {
        return McpScope.VALIDATE;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        ViewPreviewService.Created created = previewService.create(principal.applicationId(), arguments);

        StringBuilder out = new StringBuilder();
        if(!created.errors().isEmpty()) {
            out.append("# 미리보기 안 함: 화면 DSL 오류 ").append(created.errors().size()).append("건\n\n");
            for(DslIssue issue : created.errors()) {
                out.append("- ERROR `").append(issue.path()).append("` ").append(issue.message()).append("\n");
            }
            return McpToolResult.text(out.toString());
        }

        out.append("# 미리보기 (").append(created.type()).append(")\n\n")
                .append(created.url()).append("\n\n")
                .append("- 한 번만 열 수 있고 ").append(created.expiresAt().withNano(0)).append(" (서버 시각) 까지 유효합니다. 새로 열려면 preview_view 를 다시 부르세요.\n")
                .append("- 저장 전 초안입니다. 워크플로우는 실행되지 않습니다.\n");
        if(!created.workflowCodes().isEmpty()) {
            out.append("- 화면이 부르는 워크플로우: ").append(String.join(", ", created.workflowCodes())).append("\n");
        }
        for(String warning : created.warnings()) {
            out.append("- 참고: ").append(warning).append("\n");
        }
        return McpToolResult.text(out.toString());
    }
}
