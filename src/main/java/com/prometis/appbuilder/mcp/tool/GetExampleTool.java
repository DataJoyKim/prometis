package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.mcp.guide.McpGuideContent;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class GetExampleTool implements McpTool {
    private final McpGuideContent content;

    @Override
    public String name() {
        return "get_example";
    }

    @Override
    public String title() {
        return "DSL 예시";
    }

    @Override
    public String description() {
        return "검증을 통과한 예시 DSL 파일 묶음. pattern 없이 부르면 예시 목록. 파일 경로는 이 연결의 애플리케이션 폴더 기준으로 돌려준다. "
                + "예시: " + String.join(", ", content.examples().keySet()) + ".";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "pattern", Schemas.stringEnum("예시 이름. 생략하면 목록", List.copyOf(content.examples().keySet()))), List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String pattern = arguments.path("pattern").asText("").trim();
        if(pattern.isEmpty()) {
            StringBuilder out = new StringBuilder("# 예시 목록\n\n");
            content.examples().forEach((name, example) -> out.append("- `").append(name).append("` : ").append(example.title()).append("\n"));
            out.append("\n예시는 형식 참고용이다. 데이터소스 이름, 테이블, 컬럼은 get_metadata / get_table_schema 로 확인한 이 애플리케이션의 실제 값으로 바꿔 쓴다.\n");
            return McpToolResult.text(out.toString());
        }

        McpGuideContent.Example example = content.examples().get(pattern);
        if(example == null) {
            throw new McpToolException("'" + pattern + "' 예시가 없습니다. 있는 예시: " + String.join(", ", content.examples().keySet()));
        }

        StringBuilder out = new StringBuilder(example.readme().stripTrailing()).append("\n\n## 파일\n");
        example.files().forEach((path, body) -> out.append("\n### `").append(principal.applicationId()).append("/").append(path).append("`\n\n```")
                .append(fence(path)).append("\n").append(body.stripTrailing()).append("\n```\n"));
        return McpToolResult.text(out.toString());
    }

    private static String fence(String path) {
        if(path.endsWith(".json")) return "json";
        if(path.endsWith(".sql")) return "sql";
        if(path.endsWith(".js")) return "js";
        if(path.endsWith(".html")) return "html";
        return "";
    }
}
