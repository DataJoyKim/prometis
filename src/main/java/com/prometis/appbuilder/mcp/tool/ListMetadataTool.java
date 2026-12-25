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
public class ListMetadataTool implements McpTool {
    private final DslExporter dslExporter;

    @Override
    public String name() {
        return "list_metadata";
    }

    @Override
    public String title() {
        return "애플리케이션 메타데이터 목록";
    }

    @Override
    public String description() {
        return "이 연결의 애플리케이션에 지금 저장된 메타데이터(워크플로우, 쿼리, 화면, 메뉴 등)의 종류별 ID 와 표시명 목록. "
                + "새로 만들기 전에 재사용할 수 있는 것과 ID 충돌을 확인한다. kind 를 주면 그 종류만. kind: " + MetadataSupport.kinds() + ".";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "kind", Schemas.stringEnum("메타데이터 종류. 생략하면 전부",
                        Arrays.stream(DslFolder.values()).map(DslFolder::kind).toList())), List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String kind = arguments.path("kind").asText("").trim();
        DslFolder only = null;
        if(!kind.isEmpty()) {
            only = MetadataSupport.folderOf(kind)
                    .orElseThrow(() -> new McpToolException("'" + kind + "' 종류가 없습니다. 있는 종류: " + MetadataSupport.kinds()));
        }

        Map<MetadataSupport.Key, List<DslFile>> groups = MetadataSupport.group(dslExporter.export(principal.applicationId()));

        StringBuilder out = new StringBuilder("# ").append(principal.applicationId()).append(" 메타데이터\n");
        DslFolder current = null;
        int count = 0;
        for(Map.Entry<MetadataSupport.Key, List<DslFile>> entry : groups.entrySet()) {
            DslFolder folder = entry.getKey().folder();
            if(only != null && folder != only) {
                continue;
            }
            if(folder != current) {
                out.append("\n## ").append(folder.kind()).append(" (`").append(folder.path()).append("`)\n\n");
                current = folder;
            }
            String name = MetadataSupport.nameOf(entry.getValue());
            out.append("- `").append(entry.getKey().id()).append("`").append(name == null ? "" : " : " + name).append("\n");
            count++;
        }
        if(count == 0) {
            out.append("\n(없음)\n");
        }
        out.append("\n정의 전체는 get_metadata(kind, id) 로 읽는다.\n");
        return McpToolResult.text(out.toString());
    }
}
