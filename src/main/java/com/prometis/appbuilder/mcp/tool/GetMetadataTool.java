package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.console.app.deploy.dsl.DslExporter;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFile;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFolder;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class GetMetadataTool implements McpTool {
    private final DslExporter dslExporter;

    @Override
    public String name() {
        return "get_metadata";
    }

    @Override
    public String title() {
        return "메타데이터 DSL 읽기";
    }

    @Override
    public String description() {
        return "이 연결의 애플리케이션에 지금 저장된 메타데이터 하나의 DSL 파일 전체(metadata.json, query.sql, script.js, page.html, actions)를 "
                + "콘솔 Deploy 가 GitHub 에 올리는 것과 같은 형식으로 돌려준다. 비밀번호와 시크릿은 들어 있지 않고, 데이터소스의 접속 주소·계정·옵션은 가려진다(데이터소스는 이름으로만 참조하며 이 파일들은 고치지 않는다). Site 는 id 를 생략한다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "kind", Schemas.stringEnum("메타데이터 종류", Arrays.stream(DslFolder.values()).map(DslFolder::kind).toList()),
                "id", Schemas.string("메타데이터 ID (list_metadata 의 ID)")), List.of("kind"));
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String kind = arguments.path("kind").asText("").trim();
        DslFolder folder = MetadataSupport.folderOf(kind)
                .orElseThrow(() -> new McpToolException("'" + kind + "' 종류가 없습니다. 있는 종류: " + MetadataSupport.kinds()));
        String id = folder == DslFolder.SITE ? DslFolder.FIXED_SITE_ID : arguments.path("id").asText("").trim();
        if(id.isEmpty()) {
            throw new McpToolException("id 를 넣어주세요. 목록은 list_metadata 로 확인합니다.");
        }

        List<DslFile> files = MetadataSupport.group(dslExporter.export(principal.applicationId()))
                .get(new MetadataSupport.Key(folder, id));
        if(files == null || files.isEmpty()) {
            throw new McpToolException(folder.kind() + " '" + id + "' 가 이 애플리케이션에 없습니다. 목록은 list_metadata(kind=" + folder.kind() + ") 로 확인합니다.");
        }

        StringBuilder out = new StringBuilder("# ").append(folder.kind()).append(" `").append(id).append("`\n");
        for(DslFile file : files) {
            out.append("\n## `").append(file.path()).append("`\n\n```").append(fence(file.path())).append("\n")
                    .append(MetadataSupport.maskConnection(file).stripTrailing()).append("\n```\n");
        }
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
