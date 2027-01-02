package com.prometis.appbuilder.ai.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.ai.document.AiDocuments;
import com.prometis.appbuilder.ai.llm.LlmTool;
import com.prometis.appbuilder.ai.llm.LlmToolCall;
import com.prometis.appbuilder.ai.llm.LlmToolResult;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFile;
import com.prometis.appbuilder.console.app.deploy.dsl.DslIssue;
import com.prometis.appbuilder.console.app.deploy.dto.DeployImportChange;
import com.prometis.appbuilder.mcp.token.McpPrincipal;
import com.prometis.appbuilder.mcp.token.McpScope;
import com.prometis.appbuilder.mcp.tool.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.regex.Pattern;

/**
 * AI Chat 의 모델이 부를 수 있는 도구. 지식/맥락 조회와 시뮬레이션은 MCP 서버의 도구를 그대로 쓰고,
 * 파일은 초안(AiDraft)에만 쓴다. 메타데이터 DB, 업무 DB, 외부 시스템에 쓰는 도구는 없다.
 */
@Slf4j
@Component
public class AiToolbox {
    private static final List<String> MCP_TOOLS = List.of("get_node_spec", "get_view_component_spec", "get_example", "get_guide",
            "list_metadata", "get_metadata", "list_datasources", "list_permissions", "get_table_schema",
            "simulate_workflow", "test_condition", "test_script", "test_merge");
    private static final int MAX_RESULT_LENGTH = 60_000;
    private static final int MAX_SCRIPTS = 20;
    private static final Pattern DESTRUCTIVE = Pattern.compile("\\b(drop|truncate|delete\\s+from|modify\\s+column|alter\\s+column)\\b", Pattern.CASE_INSENSITIVE);

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("get_node_spec", "워크플로우 노드 명세 확인"), Map.entry("get_view_component_spec", "화면 컴포넌트 명세 확인"),
            Map.entry("get_example", "예시 확인"), Map.entry("get_guide", "가이드 확인"),
            Map.entry("list_metadata", "기존 구성 조회"), Map.entry("get_metadata", "기존 정의 읽기"),
            Map.entry("list_datasources", "데이터소스 조회"), Map.entry("list_permissions", "권한 코드 조회"),
            Map.entry("get_table_schema", "테이블 구조 조회"), Map.entry("simulate_workflow", "워크플로우 시뮬레이션"),
            Map.entry("test_condition", "조건식 테스트"), Map.entry("test_script", "스크립트 테스트"), Map.entry("test_merge", "병합 테스트"),
            Map.entry("read_files", "파일 읽기"), Map.entry("write_files", "초안 작성"), Map.entry("edit_file", "초안 수정"),
            Map.entry("delete_files", "초안에서 삭제"), Map.entry("validate_draft", "초안 검증"), Map.entry("provide_sql_script", "SQL 스크립트 작성"),
            Map.entry("search_document", "첨부 문서에서 찾기"), Map.entry("read_document", "첨부 문서 읽기"));

    private final Map<String, McpTool> mcpTools = new LinkedHashMap<>();
    private final List<LlmTool> tools = new ArrayList<>();
    private final AiDraftService draftService;
    private final ObjectMapper objectMapper;
    // 요청 스레드가 아니라 열린 세션이 없다. 지연 로딩이 되도록 도구마다 읽기 전용 트랜잭션을 연다
    private final TransactionTemplate readOnly;

    /** 질문 하나를 처리하는 동안의 상태 */
    public static class Context {
        final String applicationId;
        final Long userId;
        final AiDraft draft;
        final AiDocuments documents;
        final List<AiSqlScript> scripts = new ArrayList<>();

        Context(String applicationId, Long userId, AiDraft draft, AiDocuments documents) {
            this.applicationId = applicationId;
            this.userId = userId;
            this.draft = draft;
            this.documents = documents;
        }
    }

    public AiToolbox(McpToolRegistry registry, AiDraftService draftService, ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.draftService = draftService;
        this.objectMapper = objectMapper;
        for(String name : MCP_TOOLS) {
            McpTool tool = registry.find(name).orElseThrow(() -> new IllegalStateException("MCP 도구가 없습니다: " + name));
            mcpTools.put(name, tool);
            tools.add(new LlmTool(name, tool.description(), withoutFiles(tool.inputSchema())));
        }
        tools.add(new LlmTool("read_files", "초안을 덮은 파일 내용을 읽는다. 초안에 없으면 저장된 내용이다. 고치기 전에 읽는다.",
                Schemas.object(Schemas.props("paths", Schemas.stringArray("DSL 경로 목록 (예: view/view-object/EMP_VIEW/metadata.json)")), List.of("paths"))));
        Map<String, Object> files = Schemas.jsonArray("쓸 파일 목록");
        files.put("items", Schemas.object(Schemas.props(
                "path", Schemas.string("DSL 경로"),
                "content", Schemas.string("파일 전체 내용 (JSON 파일도 문자열)")), List.of("path", "content")));
        tools.add(new LlmTool("write_files", "초안에 파일을 새로 쓰거나 통째로 바꾼다. 서로 참조하는 파일은 한 번에 쓴다. 적용은 사용자가 한다.",
                Schemas.object(Schemas.props("files", files), List.of("files"))));
        tools.add(new LlmTool("edit_file", "파일 하나의 일부를 바꾼 것을 초안에 쓴다. old_text 는 파일에 정확히 한 번 있어야 한다. 큰 파일을 조금 고칠 때 쓴다.",
                Schemas.object(Schemas.props("path", Schemas.string("DSL 경로"), "old_text", Schemas.string("바꿀 부분 (공백과 줄바꿈까지 그대로)"),
                        "new_text", Schemas.string("새 내용")), List.of("path", "old_text", "new_text"))));
        tools.add(new LlmTool("delete_files", "초안에서 만든 파일이나 화면 액션 파일을 지운다. 저장된 메타데이터는 통째로 지울 수 없다.",
                Schemas.object(Schemas.props("paths", Schemas.stringArray("DSL 경로 목록")), List.of("paths"))));
        tools.add(new LlmTool("validate_draft", "초안을 적용했을 때의 오류와 바뀌는 메타데이터 목록을 본다. 답하기 전에 ERROR 가 0 이 되게 한다.",
                Schemas.object(Schemas.props(), List.of())));
        tools.add(new LlmTool("provide_sql_script", "테이블을 만들거나 바꿔야 할 때 사용자가 DB 에서 직접 실행할 SQL 스크립트를 전달한다. 서버는 실행하지 않는다. "
                + "DDL(CREATE/ALTER/인덱스)과 DML(초기 데이터)을 나눠 실행 순서대로 부른다.",
                Schemas.object(Schemas.props(
                        "title", Schemas.string("스크립트 제목 (예: 사원 테이블 생성)"),
                        "type", Schemas.stringEnum("종류", List.of("DDL", "DML")),
                        "datasource", Schemas.string("실행할 데이터베이스 데이터소스 이름"),
                        "sql", Schemas.string("SQL. 여러 문장은 ; 로 나눈다"),
                        "description", Schemas.string("무엇을 하는지, 실행할 때 주의할 점")), List.of("title", "type", "datasource", "sql"))));
        tools.add(new LlmTool("search_document", "사용자가 첨부한 문서(<documents>)에서 낱말이 모두 들어 있는 줄을 찾아 문서 번호와 줄 번호를 돌려준다.",
                Schemas.object(Schemas.props("query", Schemas.string("찾을 낱말. 여러 개는 띄어 쓴다 (예: 휴가 승인)")), List.of("query"))));
        tools.add(new LlmTool("read_document", "첨부한 문서를 줄 번호부터 읽는다. 길면 나눠 주고 다음에 읽을 줄을 알려준다.",
                Schemas.object(Schemas.props("document", Schemas.integer("<documents> 의 문서 번호"), "line", Schemas.integer("읽기 시작할 줄 (생략하면 처음부터)")), List.of("document"))));
    }

    public List<LlmTool> tools() {
        return tools;
    }

    public AiStep step(LlmToolCall call, String result) {
        JsonNode args = call.arguments() == null ? objectMapper.createObjectNode() : call.arguments();
        List<String> parts = new ArrayList<>();
        for(String field : List.of("table", "workflowCode", "componentType", "actionType", "functionType", "pattern", "topic", "kind", "id", "title", "path", "query")) {
            if(args.path(field).isTextual() && !args.path(field).asText().isBlank()) {
                parts.add(args.path(field).asText());
            }
        }
        args.path("paths").forEach(path -> parts.add(path.asText()));
        args.path("files").forEach(file -> parts.add(file.path("path").asText()));
        String detail = String.join(", ", parts);
        return new AiStep(call.name(), LABELS.getOrDefault(call.name(), call.name()), detail.length() > 300 ? detail.substring(0, 300) + "…" : detail, result);
    }

    public LlmToolResult run(Context context, LlmToolCall call) {
        try {
            String problem = argumentProblem(call);
            if(problem != null) {
                return new LlmToolResult(call.id(), problem, true);
            }
            String text = execute(context, call.name(), call.arguments());
            if(text.length() > MAX_RESULT_LENGTH) {
                text = text.substring(0, MAX_RESULT_LENGTH) + "\n\n... 결과가 길어 여기서 잘랐습니다. 범위를 좁혀 다시 부르세요.";
            }
            return new LlmToolResult(call.id(), text, false);
        }
        catch (McpToolException e) {
            return new LlmToolResult(call.id(), e.getMessage(), true);
        }
        catch (RuntimeException e) {
            log.warn("AI 도구 {} 실패", call.name(), e);
            return new LlmToolResult(call.id(), "도구를 실행하지 못했습니다. 다른 방법을 쓰거나 사용자에게 알리세요.", true);
        }
    }

    private String execute(Context context, String name, JsonNode args) {
        String applicationId = context.applicationId;
        McpTool mcpTool = mcpTools.get(name);
        if(mcpTool != null) {
            ObjectNode arguments = args.deepCopy();
            if("simulate_workflow".equals(name)) {
                arguments.setAll(draftService.arguments(applicationId, context.draft));
            }
            return readOnly.execute(status -> mcpTool.call(new McpPrincipal(null, applicationId, context.userId, EnumSet.allOf(McpScope.class)), arguments).text());
        }

        switch (name) {
            case "search_document" -> {
                return context.documents.search(args.path("query").asText());
            }
            case "read_document" -> {
                return context.documents.read(args.path("document").asLong(), args.path("line").asInt(1));
            }
            case "read_files" -> {
                Map<String, DslFile> saved = draftService.savedFiles(applicationId);
                StringBuilder out = new StringBuilder();
                for(JsonNode item : args.path("paths")) {
                    String path = AiDraftService.normalize(applicationId, item.asText());
                    // 데이터소스의 접속 정보는 모델에 보내지 않는다
                    String content = path.startsWith("datasource/") ? null : AiDraftService.read(saved, context.draft, path).orElse(null);
                    out.append("## ").append(path).append(context.draft.getFiles().containsKey(path) ? " (초안)" : "").append("\n\n")
                            .append(content == null ? "(없음)" : "```\n" + content.stripTrailing() + "\n```").append("\n\n");
                }
                return out.toString();
            }
            case "write_files" -> {
                Map<String, DslFile> saved = draftService.savedFiles(applicationId);
                StringBuilder out = new StringBuilder();
                int failed = 0;
                for(JsonNode file : args.path("files")) {
                    String path = AiDraftService.normalize(applicationId, file.path("path").asText());
                    try {
                        if(!file.path("content").isTextual()) {
                            throw new McpToolException("'" + path + "' 의 content 가 없습니다. 파일 내용을 문자열로 넣으세요.");
                        }
                        draftService.write(applicationId, saved, context.draft, path, file.path("content").asText());
                        out.append("- 저장: ").append(path).append("\n").append(contentProblems(context.draft, path));
                    }
                    catch (McpToolException e) {
                        failed++;
                        out.append("- 실패: ").append(e.getMessage()).append("\n");
                    }
                }
                if(failed > 0) {
                    throw new McpToolException("파일 " + failed + "개를 쓰지 못했습니다. 실패한 것만 고쳐 다시 쓰세요.\n" + out);
                }
                return out.toString();
            }
            case "edit_file" -> {
                Map<String, DslFile> saved = draftService.savedFiles(applicationId);
                String path = AiDraftService.normalize(applicationId, args.path("path").asText());
                String content = path.startsWith("datasource/") ? null : AiDraftService.read(saved, context.draft, path).orElse(null);
                if(content == null) {
                    throw new McpToolException("'" + path + "' 가 없습니다. 새 파일은 write_files 로 씁니다.");
                }
                String oldText = args.path("old_text").asText();
                int index = oldText.isEmpty() ? -1 : content.indexOf(oldText);
                if(index < 0 || content.indexOf(oldText, index + 1) >= 0) {
                    throw new McpToolException(index < 0 ? "old_text 가 파일에 없습니다. read_files 로 지금 내용을 확인하세요."
                            : "old_text 가 파일에 여러 번 있습니다. 앞뒤를 더 넣어 한 곳만 가리키게 하세요.");
                }
                draftService.write(applicationId, saved, context.draft, path,
                        content.substring(0, index) + args.path("new_text").asText() + content.substring(index + oldText.length()));
                return "저장: " + path + "\n" + contentProblems(context.draft, path);
            }
            case "delete_files" -> {
                Map<String, DslFile> saved = draftService.savedFiles(applicationId);
                for(JsonNode item : args.path("paths")) {
                    draftService.delete(applicationId, saved, context.draft, AiDraftService.normalize(applicationId, item.asText()));
                }
                return "지웠습니다.";
            }
            case "validate_draft" -> {
                return describe(draftService.inspect(applicationId, context.draft));
            }
            case "provide_sql_script" -> {
                if(context.scripts.size() >= MAX_SCRIPTS) {
                    throw new McpToolException("스크립트는 " + MAX_SCRIPTS + "개까지 전달할 수 있습니다. 합쳐서 전달하세요.");
                }
                String sql = args.path("sql").asText().strip();
                String title = args.path("title").asText().strip();
                // 같은 제목으로 다시 부르면 고친 것으로 본다
                context.scripts.removeIf(script -> script.title().equals(title));
                context.scripts.add(new AiSqlScript(title, args.path("type").asText(), args.path("datasource").asText(), sql,
                        args.path("description").asText(""), DESTRUCTIVE.matcher(sql).find()));
                return "사용자에게 전달했습니다. 아직 실행되지 않았으므로 get_table_schema 에는 보이지 않습니다.";
            }
            default -> throw new McpToolException("'" + name + "' 도구가 없습니다.");
        }
    }

    // 나중에 몰아서 고치지 않게 화면을 쓴 바로 뒤에 구조 문제를 알려준다
    private static String contentProblems(AiDraft draft, String path) {
        List<DslIssue> issues = AiDraftService.contentIssues(path, draft.getFiles().get(path) == null ? null : draft.getFiles().get(path).content());
        if(issues.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder("  이대로는 제대로 보이거나 동작하지 않습니다. 다음을 고쳐 다시 쓰세요.\n");
        issues.forEach(issue -> out.append("  - ").append(issue.level()).append(" ").append(issue.message()).append("\n"));
        return out.toString();
    }

    public static String describe(AiDraftService.Inspection inspection) {
        List<DslIssue> errors = inspection.errors();
        StringBuilder out = new StringBuilder(errors.isEmpty() ? "검증 통과" : "검증 실패")
                .append(" (ERROR ").append(errors.size()).append(", WARNING ").append(inspection.issues().size() - errors.size()).append(")\n");
        inspection.issues().forEach(issue -> out.append("- ").append(issue.level()).append(" `").append(issue.path()).append("` ").append(issue.message()).append("\n"));
        out.append("\n적용하면 바뀌는 메타데이터:\n");
        for(DeployImportChange change : inspection.changes()) {
            out.append("- ").append(change.action()).append(" ").append(change.kind()).append(" ").append(change.id()).append("\n");
        }
        if(inspection.changes().isEmpty()) {
            out.append("(없음)\n");
        }
        if(!inspection.conflicts().isEmpty()) {
            out.append("\n초안을 쓴 뒤 저장된 내용이 바뀐 파일: ").append(String.join(", ", inspection.conflicts())).append("\n");
        }
        return out.toString();
    }

    // 모델이 만든 인자는 잘려 있거나 형식이 다를 수 있으므로 실행하기 전에 스키마의 필수 항목과 기본 형식을 본다
    private String argumentProblem(LlmToolCall call) {
        LlmTool tool = tools.stream().filter(candidate -> candidate.name().equals(call.name())).findFirst().orElse(null);
        if(tool == null) {
            return "'" + call.name() + "' 도구가 없습니다.";
        }
        if(call.arguments() == null) {
            return "인자가 올바른 JSON 객체가 아닙니다. 다시 부르세요.";
        }
        JsonNode schema = objectMapper.valueToTree(tool.inputSchema());
        for(JsonNode required : schema.path("required")) {
            if(call.arguments().path(required.asText()).isMissingNode() || call.arguments().path(required.asText()).isNull()) {
                return "필수 인자 '" + required.asText() + "' 가 없습니다. 모든 인자를 넣어 다시 부르세요.";
            }
        }
        for(Iterator<Map.Entry<String, JsonNode>> fields = schema.path("properties").fields(); fields.hasNext(); ) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode value = call.arguments().path(field.getKey());
            if(value.isMissingNode() || value.isNull()) {
                continue;
            }
            boolean valid = switch (field.getValue().path("type").asText()) {
                case "string" -> value.isTextual();
                case "array" -> value.isArray();
                case "object" -> value.isObject();
                default -> true;
            };
            if(!valid) {
                return "인자 '" + field.getKey() + "' 의 형식이 다릅니다 (" + field.getValue().path("type").asText() + " 이어야 합니다).";
            }
        }
        return null;
    }

    // 초안은 서버가 넣으므로 모델에게는 files / deletedPaths 를 보이지 않는다
    @SuppressWarnings("unchecked")
    private static Map<String, Object> withoutFiles(Map<String, Object> schema) {
        Map<String, Object> copy = new LinkedHashMap<>(schema);
        Map<String, Object> properties = new LinkedHashMap<>((Map<String, Object>) schema.get("properties"));
        properties.remove("files");
        properties.remove("deletedPaths");
        copy.put("properties", properties);
        return copy;
    }
}
