package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFolder;
import com.prometis.appbuilder.mcp.guide.McpGuideContent;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class GetGuideTool implements McpTool {
    static final String INDEX = "index";
    static final String DSL_STRUCTURE = "dsl-structure";

    private final McpGuideContent content;

    @Override
    public String name() {
        return "get_guide";
    }

    @Override
    public String title() {
        return "Prometis DSL 가이드";
    }

    @Override
    public String description() {
        return "Prometis DSL 작성 가이드를 읽는다. topic 없이 부르면 목차(작업 순서, 주제 목록, 노드·예시 목록)를 돌려준다. "
                + "주제: " + String.join(", ", content.guides().keySet()) + ".";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "topic", Schemas.string("읽을 주제. 생략하면 목차")), List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String topic = arguments.path("topic").asText("").trim();
        if(topic.isEmpty()) {
            topic = INDEX;
        }

        String text = content.guides().get(topic);
        if(text == null) {
            throw new McpToolException("'" + topic + "' 주제가 없습니다. 있는 주제: " + String.join(", ", content.guides().keySet()));
        }

        StringBuilder out = new StringBuilder(text.stripTrailing()).append("\n");
        if(INDEX.equals(topic)) {
            out.append("\n## 주제 목록 (get_guide topic)\n\n");
            content.guides().forEach((name, body) -> {
                if(!INDEX.equals(name)) {
                    out.append("- `").append(name).append("` : ").append(titleOf(body)).append("\n");
                }
            });
            out.append("\n## 노드 명세 (get_node_spec functionType)\n\n");
            content.nodes().forEach((name, body) -> out.append("- `").append(name).append("` : ").append(titleOf(body)).append("\n"));
            out.append("\n## 예시 (get_example pattern)\n\n");
            content.examples().forEach((name, example) -> out.append("- `").append(name).append("` : ").append(example.title()).append("\n"));
        }
        if(DSL_STRUCTURE.equals(topic)) {
            out.append("\n").append(folderTable(principal.applicationId()));
        }
        return McpToolResult.text(out.toString());
    }

    // DslFolder 에서 만든 표 (서버 코드와 항상 같다)
    static String folderTable(String applicationId) {
        StringBuilder out = new StringBuilder("## 메타데이터 종류별 파일 위치 (서버 코드에서 생성)\n\n");
        out.append("| kind | 파일 | ID 필드 | 필수 필드 | 함께 두는 파일 |\n|---|---|---|---|---|\n");
        for(DslFolder folder : DslFolder.values()) {
            String file = folder == DslFolder.SITE
                    ? folder.filePath(applicationId, DslFolder.FIXED_SITE_ID)
                    : folder.filePath(applicationId, "{" + folder.idField() + "}");
            StringBuilder parts = new StringBuilder();
            if(folder.has(DslFolder.Part.SQL)) parts.append("`query.sql` ");
            if(folder.has(DslFolder.Part.SCRIPT)) parts.append("`script.js` ");
            if(folder.has(DslFolder.Part.PAGE)) parts.append("`page.html`(FILE 화면) ");
            if(folder.has(DslFolder.Part.ACTION)) parts.append("`actions/{actionName}/metadata.json` (+`script.js`) ");
            out.append("| ").append(folder.kind())
                    .append(" | `").append(file).append("`")
                    .append(" | ").append(folder.idField() == null ? "-" : "`" + folder.idField() + "`")
                    .append(" | ").append(folder.requiredFields().isEmpty() ? "-" : String.join(", ", folder.requiredFields()))
                    .append(" | ").append(parts.length() == 0 ? "-" : parts.toString().trim())
                    .append(" |\n");
        }
        out.append("\n모든 문서는 `\"kind\"` 와 `\"version\": 1` 로 시작한다.\n");
        return out.toString();
    }

    static String titleOf(String markdown) {
        return markdown.lines().filter(line -> line.startsWith("#")).findFirst()
                .map(line -> line.replaceFirst("^#+\\s*", "").trim()).orElse("");
    }
}
