package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.mcp.guide.McpGuideContent;
import com.prometis.appbuilder.mcp.guide.ViewComponentCatalog;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class GetViewComponentSpecTool implements McpTool {
    private static final String OVERVIEW = "overview";

    private final McpGuideContent content;
    private final ViewComponentCatalog catalog;

    @Override
    public String name() {
        return "get_view_component_spec";
    }

    @Override
    public String title() {
        return "화면빌더 컴포넌트·액션 명세";
    }

    @Override
    public String description() {
        return "화면빌더(VIEW_BUILDER) 화면 DSL 의 구조와 컴포넌트/액션 명세. 인자 없이 부르면 구조 설명과 컴포넌트·액션 목록, "
                + "componentType 을 주면 그 컴포넌트의 기본 옵션·자식 규칙·옵션 패널 정의, actionType 을 주면 그 액션의 옵션 정의를 "
                + "지금 서버의 화면빌더 JS 그대로 돌려준다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "componentType", Schemas.stringEnum("컴포넌트 type", List.copyOf(catalog.components().keySet())),
                "actionType", Schemas.stringEnum("화면 액션 type", List.copyOf(catalog.actions().keySet()))), List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String componentType = arguments.path("componentType").asText("").trim();
        String actionType = arguments.path("actionType").asText("").trim();

        if(!componentType.isEmpty()) {
            ViewComponentCatalog.Entry entry = catalog.components().get(componentType);
            if(entry == null) {
                throw new McpToolException("'" + componentType + "' 컴포넌트가 없습니다. 있는 컴포넌트: " + String.join(", ", catalog.components().keySet()));
            }
            String note = OVERVIEW.equals(componentType) ? null : content.views().get(componentType);
            return McpToolResult.text((note == null ? "" : note.stripTrailing() + "\n\n")
                    + render("컴포넌트 `" + entry.type() + "` (" + entry.className() + ".js)", entry));
        }
        if(!actionType.isEmpty()) {
            ViewComponentCatalog.Entry entry = catalog.actions().get(actionType);
            if(entry == null) {
                throw new McpToolException("'" + actionType + "' 액션이 없습니다. 있는 액션: " + String.join(", ", catalog.actions().keySet()));
            }
            return McpToolResult.text(render("화면 액션 `" + entry.type() + "` (" + entry.className() + ".js)", entry));
        }

        StringBuilder out = new StringBuilder();
        String overview = content.views().get(OVERVIEW);
        if(overview != null) {
            out.append(overview.stripTrailing()).append("\n\n");
        }
        out.append("## 컴포넌트 type 목록\n\n");
        catalog.components().forEach((type, entry) -> out.append("- `").append(type).append("`\n"));
        out.append("\n## 화면 액션 type 목록\n\n");
        catalog.actions().forEach((type, entry) -> out.append("- `").append(type).append("`\n"));
        return McpToolResult.text(out.toString());
    }

    private static String render(String title, ViewComponentCatalog.Entry entry) {
        StringBuilder out = new StringBuilder("# ").append(title).append("\n\n");
        out.append("아래는 지금 서버가 내려주는 화면빌더 JS 의 정의를 그대로 옮긴 것이다.\n");
        Map<String, String> labels = Map.of(
                "componentOptions", "옵션과 화면빌더의 처음 값 (DSL 의 컴포넌트 객체에 type 과 함께 적는다. 생략하면 이 값이 들어가지 않는다)",
                "componentContainerConfig", "자식을 받는 영역 (allowedComponentIds 가 있으면 그 type 만 children 에 둘 수 있다)",
                "afterAddComponent", "화면빌더에서 마우스로 끌어다 놓을 때만 만드는 자식 (DSL 에는 만들어지지 않으므로 children 에 직접 적는다)",
                "optionPanelView", "옵션 패널 (각 옵션 키의 화면 이름과 의미)",
                "actionOptions", "액션 옵션 (액션 metadata.json 의 contents 에 들어가는 키)");
        entry.sections().forEach((method, body) -> {
            out.append("\n## ").append(labels.getOrDefault(method, method)).append("\n\n```js\n").append(body).append("\n```\n");
        });
        return out.toString();
    }
}
