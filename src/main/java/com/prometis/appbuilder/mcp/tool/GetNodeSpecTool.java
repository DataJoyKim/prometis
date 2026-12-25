package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.app.node.code.FunctionType;
import com.prometis.appbuilder.app.node.code.MessageType;
import com.prometis.appbuilder.app.node.code.NodeMessagePolicy;
import com.prometis.appbuilder.mcp.guide.McpGuideContent;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class GetNodeSpecTool implements McpTool {
    private final McpGuideContent content;

    @Override
    public String name() {
        return "get_node_spec";
    }

    @Override
    public String title() {
        return "워크플로우 노드 명세";
    }

    @Override
    public String description() {
        return "워크플로우 노드 종류(functionType)별 명세: DSL 필드, 허용 IN/OUT 메시지 유형, 실행 규칙, 실패 규칙, 입출력 예시. "
                + "functionType 없이 부르면 노드 종류와 메시지 유형 표를 돌려준다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Schemas.object(Schemas.props(
                "functionType", Schemas.stringEnum("노드 종류. 생략하면 목록",
                        Arrays.stream(FunctionType.values()).map(Enum::name).toList())), List.of());
    }

    @Override
    public McpScope scope() {
        return McpScope.READ;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        String value = arguments.path("functionType").asText("").trim().toUpperCase(Locale.ROOT);
        if(value.isEmpty()) {
            return McpToolResult.text(policyTable() + "\n각 노드의 자세한 규칙은 functionType 을 넣어 다시 부르세요.\n");
        }

        FunctionType type = Arrays.stream(FunctionType.values()).filter(t -> t.name().equals(value)).findFirst()
                .orElseThrow(() -> new McpToolException("'" + value + "' 노드 종류가 없습니다. 있는 종류: "
                        + Arrays.stream(FunctionType.values()).map(Enum::name).collect(Collectors.joining(", "))));

        StringBuilder out = new StringBuilder();
        String spec = content.nodes().get(type.name());
        out.append(spec == null ? "# " + type.name() + "\n\n아직 작성된 명세가 없습니다. get_example 과 get_metadata 로 실제 정의를 참고하세요.\n" : spec.stripTrailing() + "\n");
        out.append("\n## 허용 메시지 유형 (서버 코드에서 생성)\n\n");
        out.append("- IN (`requestMessageType`): ").append(types(NodeMessagePolicy.allowedIn(type))).append("\n");
        out.append("- OUT (`responseMessageType`): ").append(types(NodeMessagePolicy.allowedOut(type))).append("\n");
        out.append("- 첫 번째 값이 기본값이다. 허용되지 않는 유형은 저장/검증에서 거부된다. `requestMessageId`/`responseMessageId` 는 SELECT 일 때만 쓴다.\n");
        return McpToolResult.text(out.toString());
    }

    static String policyTable() {
        StringBuilder out = new StringBuilder("# 노드 종류와 메시지 유형 (서버 코드에서 생성)\n\n");
        out.append("| functionType | IN | OUT |\n|---|---|---|\n");
        for(FunctionType type : FunctionType.values()) {
            out.append("| `").append(type.name()).append("` | ")
                    .append(types(NodeMessagePolicy.allowedIn(type))).append(" | ")
                    .append(types(NodeMessagePolicy.allowedOut(type))).append(" |\n");
        }
        out.append("\nSELECT = 메시지 하나(ID 지정), NONE = 없음, ALL = 메시지 저장소 전체(`{messageId: rows}`). 첫 번째 값이 기본값.\n");
        return out.toString();
    }

    private static String types(List<MessageType> types) {
        return types.stream().map(Enum::name).collect(Collectors.joining(" / "));
    }
}
