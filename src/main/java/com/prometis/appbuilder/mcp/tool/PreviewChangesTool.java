package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.console.app.deploy.dto.DeployImportChange;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class PreviewChangesTool implements McpTool {
    private final DslCheckService checkService;

    @Override
    public String name() {
        return "preview_changes";
    }

    @Override
    public String title() {
        return "변경 목록 미리보기";
    }

    @Override
    public String description() {
        return "작성한 DSL 을 반영하면 이 애플리케이션의 어떤 메타데이터가 생기고(CREATE) 바뀌고(UPDATE) 지워지는지(DELETE), "
                + "콘솔 Deploy > Deploy 미리보기와 같은 계산으로 보여준다. 사용자에게 변경을 요약할 때 쓴다. 저장하지 않는다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(ValidateDslTool.FILE_ARGUMENTS, List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.VALIDATE;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        DslCheckService.Result result = checkService.check(principal.applicationId(), arguments);

        StringBuilder out = new StringBuilder("# 변경 목록 (").append(result.changes().size()).append("건)\n\n");
        if(result.changes().isEmpty()) {
            out.append("바뀌는 메타데이터가 없습니다. 보낸 파일이 지금 정의와 같습니다.\n");
        }
        for(DeployImportChange change : result.changes()) {
            out.append("- **").append(change.action()).append("** ").append(change.kind()).append(" `").append(change.id()).append("`\n");
            for(DeployImportChange.FileChange file : change.files()) {
                out.append("  - ").append(file.status()).append(" `").append(principal.applicationId()).append("/").append(file.path()).append("`\n");
            }
        }
        out.append("\n검증: ERROR ").append(result.errorCount()).append(", WARNING ").append(result.warningCount())
                .append(result.errorCount() > 0 ? " — validate_dsl 로 오류를 먼저 고치세요." : "").append("\n");
        out.append("반영은 사용자가 DSL 저장소에 커밋한 뒤 콘솔 Deploy > Deploy 에서 한다.\n");
        return McpToolResult.text(out.toString());
    }
}
