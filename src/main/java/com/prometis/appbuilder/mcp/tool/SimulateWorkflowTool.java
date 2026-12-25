package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.app.workflow.log.NodeExecutionTrace;
import com.prometis.appbuilder.console.app.deploy.dsl.DslIssue;
import com.prometis.appbuilder.mcp.simulate.MockNodeExecutor;
import com.prometis.appbuilder.mcp.simulate.WorkflowSimulator;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SimulateWorkflowTool implements McpTool {
    static final int RESPONSE_LENGTH = 8_000;
    static final int DATA_LENGTH = 1_500;

    private final WorkflowSimulator simulator;

    @Override
    public String name() {
        return "simulate_workflow";
    }

    @Override
    public String title() {
        return "워크플로우 시뮬레이션";
    }

    @Override
    public String description() {
        return "초안 DSL(files, 이 애플리케이션 정의에 덮어씀)의 워크플로우를 실제 실행 엔진으로 돌려 보고 응답과 노드별 실행 기록을 돌려준다. "
                + "SQL·엔티티·REST 호출·알림·파일·플러그인 노드는 실제로 실행하지 않고 mocks 의 행을 돌려준다(없으면 빈 결과, unmockedCalls 에 기록). "
                + "조건분기·반복·병합·워크플로우 호출·에러메시지·코드·메시지 처리는 실제로 실행한다. 인증·권한 검사와 실행 로그는 없다. 아무것도 저장하지 않는다. "
                + "정상 요청과 예외 요청(빈 결과, 조건 불일치 등)을 각각 돌려 본다. mock 행의 컬럼은 get_table_schema 의 실제 컬럼과 쿼리 SELECT 별칭에 맞춘다.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new java.util.LinkedHashMap<>(ValidateDslTool.FILE_ARGUMENTS);
        props.put("workflowCode", Schemas.string("실행할 워크플로우 코드"));
        props.put("request", Schemas.jsonObject("요청 본문 {메시지ID: [행...]}. 예: {\"searchParam\": [{\"keyword\": \"개발\"}]}"));
        props.put("mocks", Schemas.jsonObject("외부 노드 결과. {\"SQL:EMP_LIST\": [행...]} (부를 때마다 같은 행), "
                + "{\"SQL:EMP_LIST\": [[1번째 호출 행...], [2번째...]]} (호출 순서별), {\"REST_CLIENT:X\": {\"failure\": \"메시지\"}} (실패). "
                + "키는 {FunctionType}:{functionName}"));
        return Schemas.object(props, List.of("workflowCode"));
    }

    @Override
    public McpScope scope() {
        return McpScope.VALIDATE;
    }

    @Override
    public McpToolResult call(McpPrincipal principal, JsonNode arguments) {
        WorkflowSimulator.Simulation result = simulator.simulate(principal.applicationId(), arguments);

        StringBuilder out = new StringBuilder();
        if(!result.errors().isEmpty()) {
            out.append("# 시뮬레이션 안 함: DSL 검증 오류 ").append(result.errors().size()).append("건\n\n");
            for(DslIssue issue : result.errors()) {
                out.append("- ERROR `").append(issue.path()).append("` ").append(issue.message()).append("\n");
            }
            out.append("\nvalidate_dsl 로 오류를 먼저 고치세요.\n");
            return McpToolResult.text(out.toString());
        }

        String workflowCode = arguments.path("workflowCode").asText();
        if(result.failure() != null) {
            out.append("# 시뮬레이션 중단: `").append(workflowCode).append("`\n\n").append(result.failure()).append("\n");
        }
        else {
            out.append("# 시뮬레이션: `").append(workflowCode).append("` → ").append(result.response().getResultType())
                    .append(" ").append(result.response().getStatus()).append(" ").append(result.response().getCode()).append("\n\n");
            out.append("## 응답\n\n```json\n").append(Texts.cut(Texts.json(result.response()), RESPONSE_LENGTH)).append("\n```\n");
        }

        out.append("\n## 노드 실행 (").append(result.trace().size()).append(")\n\n");
        if(result.trace().isEmpty()) {
            out.append("(실행된 노드 없음)\n");
        }
        for(NodeExecutionTrace.Entry entry : result.trace()) {
            out.append("  ".repeat(Math.max(0, entry.getDepth() - 1)))
                    .append(entry.getSeq()).append(". ").append(mark(entry)).append(" ").append(entry.getResultType())
                    .append(" `").append(entry.getNodeId()).append("` ").append(entry.getFunctionType());
            if(entry.getFunctionName() != null && !entry.getFunctionName().isBlank()) {
                out.append(" ").append(entry.getFunctionName());
            }
            if(entry.getDepth() > 1) {
                out.append(" (워크플로우 ").append(entry.getWorkflowCode()).append(")");
            }
            if(entry.getLoopPath() != null && !entry.getLoopPath().isBlank()) {
                out.append(" [반복 행 ").append(entry.getLoopPath()).append("]");
            }
            out.append("\n");
            String indent = "  ".repeat(Math.max(0, entry.getDepth() - 1)) + "   ";
            out.append(indent).append("- 요청: ").append(Texts.cut(entry.getRequestData(), DATA_LENGTH)).append("\n");
            out.append(indent).append("- 응답: ").append(Texts.cut(entry.getResponseData(), DATA_LENGTH)).append("\n");
            if(entry.getErrorMessage() != null && !entry.getErrorMessage().isBlank()) {
                out.append(indent).append("- 메시지: ").append(entry.getErrorMessage()).append("\n");
            }
        }
        if(result.droppedNodes() > 0) {
            out.append("\n... 노드 ").append(result.droppedNodes()).append("개는 기록하지 않았습니다 (최대 ").append(result.trace().size()).append("개).\n");
        }

        if(!result.unmockedCalls().isEmpty()) {
            out.append("\n## mock 없이 실행된 노드 (빈 결과로 성공 처리)\n\n");
            for(MockNodeExecutor.UnmockedCall call : result.unmockedCalls()) {
                out.append("- `").append(call.key()).append("` 입력: ").append(Texts.cut(Texts.json(call.params()), DATA_LENGTH)).append("\n");
            }
        }
        return McpToolResult.text(out.toString());
    }

    private static String mark(NodeExecutionTrace.Entry entry) {
        if(entry.getResultType() == null) {
            return "…";
        }
        return switch (entry.getResultType()) {
            case SUCCESS -> "✓";
            case FAILURE -> "✗";
            case STOPPED -> "■";
        };
    }
}
