package com.prometis.appbuilder.mcp.preview;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.app.view.code.ObjectType;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFolder;
import com.prometis.appbuilder.console.app.deploy.dsl.DslImportPlanner;
import com.prometis.appbuilder.console.app.deploy.dsl.DslImporter;
import com.prometis.appbuilder.console.app.deploy.dsl.DslIssue;
import com.prometis.appbuilder.console.app.deploy.dsl.DslJson;
import com.prometis.appbuilder.mcp.McpProperties;
import com.prometis.appbuilder.mcp.tool.DslCheckService;
import com.prometis.appbuilder.mcp.tool.McpToolException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 초안 DSL 의 화면을 브라우저에서 볼 수 있는 미리보기를 만든다. 아무것도 저장하지 않는다.
 *  - 화면 정의, 액션, 공통코드는 이 애플리케이션의 지금 정의에 초안을 덮은 DSL 에서 읽는다
 *  - SQL 코드는 실행하지 않는다(빈 목록). 화면이 부르는 워크플로우는 실행하지 않고 workflowResponses 의 응답을 돌려준다
 */
@Service
@RequiredArgsConstructor
public class ViewPreviewService {
    private static final String PATH = "/mcp/preview/";

    private final DslCheckService checkService;
    private final ViewPreviewStore store;
    private final McpProperties properties;
    private final ObjectMapper objectMapper;

    public record Created(String url, LocalDateTime expiresAt, ObjectType type, List<String> workflowCodes, List<String> warnings,
                          List<DslIssue> errors) {
        /** 같은 서버 안에서 여는 주소. 콘솔은 public-base-url 과 다른 주소로 열려 있을 수 있다 */
        public String path() {
            return url == null ? null : url.substring(url.indexOf(PATH));
        }
    }

    @Transactional(readOnly = true)
    public Created create(String applicationId, JsonNode arguments) {
        String objectCode = arguments.path("objectCode").asText("").trim();
        if(objectCode.isEmpty()) {
            throw new McpToolException("objectCode 를 넣어주세요.");
        }
        Map<String, Object> workflowResponses = readWorkflowResponses(arguments.path("workflowResponses"));

        DslCheckService.Overlay overlay = checkService.overlay(applicationId, arguments, false);
        String viewPath = DslFolder.VIEW_OBJECT.path() + "/" + objectCode + "/";
        List<DslIssue> errors = checkService.check(applicationId, overlay).issues().stream()
                .filter(DslIssue::isError)
                .filter(issue -> issue.path() != null && issue.path().contains(viewPath))
                .toList();
        if(!errors.isEmpty()) {
            return new Created(null, null, null, List.of(), List.of(), errors);
        }

        return create(applicationId, objectCode, overlay.resultContents(), workflowResponses, List.of());
    }

    /**
     * 화면빌더가 편집 중인(저장하지 않은) 컴포넌트 배치의 미리보기. 액션, 코드, 공통코드는 저장된 것을 쓴다.
     * 만드는 중인 화면도 볼 수 있어야 하므로 화면 정의에 문제가 있어도 막지 않고 errors 로 알려만 준다.
     *
     * @param content 컴포넌트 배열 (ViewObjectContent 에 저장하는 DSL)
     */
    @Transactional(readOnly = true)
    public Created createFromContent(String applicationId, String objectCode, JsonNode content) {
        if(content == null || !content.isArray()) {
            throw new McpToolException("화면 내용은 컴포넌트의 배열이어야 합니다.");
        }
        DslCheckService.Overlay saved = checkService.overlay(applicationId, objectMapper.createObjectNode(), false);
        Map<String, String> dsl = new TreeMap<>(saved.resultContents());
        String path = DslFolder.VIEW_OBJECT.path() + "/" + objectCode + "/metadata.json";
        if(!dsl.containsKey(path)) {
            throw new McpToolException("화면 '" + objectCode + "' 가 없습니다.");
        }
        ObjectNode metadata;
        try {
            metadata = (ObjectNode) DslJson.read(dsl.get(path));
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        if("FILE".equals(metadata.path("type").asText())) {
            throw new McpToolException("화면빌더 화면만 미리볼 수 있습니다.");
        }
        metadata.set("content", content);
        dsl.put(path, DslJson.write(metadata));

        List<DslIssue> errors = checkService.check(applicationId, new DslCheckService.Overlay(saved.localFiles(), dsl)).issues().stream()
                .filter(DslIssue::isError)
                .filter(issue -> issue.path() != null && issue.path().endsWith(path))
                .toList();
        return create(applicationId, objectCode, dsl, Map.of(), errors);
    }

    private Created create(String applicationId, String objectCode, Map<String, String> dsl, Map<String, Object> workflowResponses, List<DslIssue> errors) {
        DslImporter.DslDocument document = DslImportPlanner.document(applicationId, DslFolder.VIEW_OBJECT, objectCode, dsl);
        if(document == null) {
            throw new McpToolException("화면 '" + objectCode + "' 가 초안과 이 애플리케이션 정의에 없습니다.");
        }
        JsonNode metadata = document.metadata();
        ObjectType type = "FILE".equals(metadata.path("type").asText()) ? ObjectType.FILE : ObjectType.VIEW_BUILDER;

        List<String> warnings = new ArrayList<>();
        Set<String> workflowCodes = new TreeSet<>();
        List<Map<String, Object>> actions = new ArrayList<>();
        for(DslImporter.ActionDocument action : document.actions()) {
            JsonNode node = action.metadata();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("objectCode", objectCode);
            row.put("actionName", action.actionName());
            row.put("displayName", text(node, "displayName"));
            row.put("type", text(node, "type"));
            row.put("argsName", text(node, "argsName"));
            row.put("initOrder", node.path("initOrder").isInt() ? node.path("initOrder").intValue() : null);
            row.put("contents", jsonText(node.get("contents")));
            row.put("script", action.script());
            actions.add(row);
            if("WORKFLOW".equals(text(node, "type"))) {
                String code = node.path("contents").path("workflowCode").asText("");
                if(!code.isBlank()) {
                    workflowCodes.add(code);
                }
            }
        }

        Map<String, Object> definition = null;
        String source = null;
        if(type == ObjectType.FILE) {
            source = document.page();
            if(source == null) {
                throw new McpToolException("FILE 화면 '" + objectCode + "' 의 page.html 이 초안과 이 애플리케이션 정의에 없습니다.");
            }
        }
        else {
            String content = jsonText(metadata.get("content"));
            if(content == null) {
                throw new McpToolException("화면 '" + objectCode + "' 의 content 가 없습니다.");
            }
            Map<String, Object> viewObject = new LinkedHashMap<>();
            viewObject.put("objectCode", objectCode);
            viewObject.put("objectName", text(metadata, "objectName"));
            viewObject.put("type", type.name());
            viewObject.put("useToolbar", metadata.path("useToolbar").asBoolean(false));
            Map<String, Object> viewObjectContent = new LinkedHashMap<>();
            viewObjectContent.put("objectCode", objectCode);
            viewObjectContent.put("content", content);

            definition = new LinkedHashMap<>();
            definition.put("viewObject", viewObject);
            definition.put("viewObjectContent", viewObjectContent);
            definition.put("viewActions", actions);
            definition.put("codeMap", codeMapOf(applicationId, metadata, dsl, warnings));
        }

        for(String code : workflowCodes) {
            if(!workflowResponses.containsKey(code)) {
                warnings.add("워크플로우 '" + code + "' 의 응답(workflowResponses)이 없어 빈 contents 로 성공 처리합니다.");
            }
        }

        ViewPreviewStore.Created created = store.put(new ViewPreview.Draft(applicationId, objectCode, type, definition, source, workflowResponses));
        return new Created(baseUrl() + PATH + created.token(), created.expiresAt(), type, new ArrayList<>(workflowCodes), warnings, errors);
    }

    // 런타임 화면의 codeMap: {target: [{code, name}]}. 공통코드는 DSL 에서 읽고, SQL 코드는 실행하지 않는다
    private Map<String, Object> codeMapOf(String applicationId, JsonNode metadata, Map<String, String> dsl, List<String> warnings) {
        Map<String, Object> codeMap = new LinkedHashMap<>();
        for(JsonNode code : iterable(metadata.get("codes"))) {
            String target = text(code, "target");
            if(target == null || target.isBlank()) {
                continue;
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            if("COMMON_CODE".equals(text(code, "type"))) {
                String content = dsl.get(DslFolder.COMMON_CODE.path() + "/" + target + DslFolder.FILE_EXTENSION);
                if(content == null) {
                    warnings.add("공통코드 '" + target + "' 가 없어 빈 목록입니다.");
                }
                else {
                    List<JsonNode> codes = new ArrayList<>();
                    try {
                        iterable(DslJson.read(content).get("codes")).forEach(codes::add);
                    }
                    catch (Exception e) {
                        warnings.add("공통코드 '" + target + "' 를 읽지 못해 빈 목록입니다.");
                    }
                    codes.sort(Comparator.comparingInt(node -> node.path("orderNum").asInt(Integer.MAX_VALUE)));
                    for(JsonNode node : codes) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("code", text(node, "code"));
                        row.put("name", text(node, "name"));
                        rows.add(row);
                    }
                }
            }
            else {
                warnings.add("SQL 코드 '" + target + "' 는 미리보기에서 실행하지 않아 빈 목록입니다.");
            }
            codeMap.put(target, rows);
        }
        return codeMap;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readWorkflowResponses(JsonNode node) {
        if(node == null || node.isMissingNode() || node.isNull()) {
            return new LinkedHashMap<>();
        }
        if(!node.isObject()) {
            throw new McpToolException("workflowResponses 는 {workflowCode: {메시지ID: [행...]}} 객체여야 합니다.");
        }
        node.fields().forEachRemaining(entry -> {
            if(!entry.getValue().isObject()) {
                throw new McpToolException("workflowResponses '" + entry.getKey() + "' 는 {메시지ID: [행...]} 객체여야 합니다.");
            }
            entry.getValue().fields().forEachRemaining(message -> {
                if(!message.getValue().isArray()) {
                    throw new McpToolException("workflowResponses '" + entry.getKey() + "." + message.getKey() + "' 는 행 배열이어야 합니다.");
                }
            });
        });
        return objectMapper.convertValue(node, LinkedHashMap.class);
    }

    private String baseUrl() {
        if(properties.publicBaseUrl() != null) {
            return properties.publicBaseUrl().replaceAll("/+$", "");
        }
        try {
            return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
        }
        catch (IllegalStateException e) {
            return "";
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String jsonText(JsonNode node) {
        if(node == null || node.isNull()) {
            return null;
        }
        return node.isContainerNode() ? node.toString() : node.asText();
    }

    private static Iterable<JsonNode> iterable(JsonNode node) {
        return node == null || !node.isArray() ? List.of() : node;
    }
}
