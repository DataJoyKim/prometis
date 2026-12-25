package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.console.app.deploy.dsl.DslIssue;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ValidateDslTool implements McpTool {
    static final Map<String, Object> FILE_ARGUMENTS = Schemas.props(
            "files", Schemas.stringMap("바꾸거나 새로 만든 파일. {저장소 최상위 기준 경로({applicationId}/...): 파일 내용}. 바꾸지 않은 파일은 보내지 않는다"),
            "deletedPaths", Schemas.stringArray("지울 파일 경로. 메타데이터 하나를 지우려면 그 메타데이터의 파일을 모두 넣는다"));

    private final DslCheckService checkService;

    @Override
    public String name() {
        return "validate_dsl";
    }

    @Override
    public String title() {
        return "DSL 검증";
    }

    @Override
    public String description() {
        return "작성한 DSL 을 이 애플리케이션의 지금 메타데이터에 덮어썼을 때 콘솔 Deploy 가 막는 문제가 있는지 검사한다 "
                + "(파일 위치·ID, 필수 필드, 파일 간 참조, 워크플로우 그래프·메시지 유형·반복 규칙, cron 등). ERROR 가 0 이 될 때까지 고친다. 저장하지 않는다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(FILE_ARGUMENTS, List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.VALIDATE;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        DslCheckService.Result result = checkService.check(principal.applicationId(), arguments);

        StringBuilder out = new StringBuilder();
        out.append(result.errorCount() == 0 ? "# 검증 통과" : "# 검증 실패").append(" (ERROR ").append(result.errorCount())
                .append(", WARNING ").append(result.warningCount()).append(")\n\n");
        for(DslIssue issue : result.issues()) {
            out.append("- ").append(issue.level()).append(" `").append(issue.path()).append("` ").append(issue.message()).append("\n");
        }
        if(result.issues().isEmpty()) {
            out.append("문제가 없습니다.\n");
        }
        out.append("\n메타데이터 변경: ").append(result.changes().size()).append("건 (자세히는 preview_changes)\n");
        return McpToolResult.text(out.toString());
    }
}
