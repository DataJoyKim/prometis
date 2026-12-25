package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.prometis.appbuilder.console.app.deploy.dsl.*;
import com.prometis.appbuilder.console.app.deploy.dto.DeployImportChange;
import com.prometis.appbuilder.mcp.McpProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * validate_dsl / preview_changes 가 같이 쓰는 계산. 아무것도 저장하지 않는다.
 *
 * Claude 가 보낸 파일은 바꾼(또는 새로 만든) 파일만이다. 이 애플리케이션의 지금 메타데이터를 DSL 로 만든 것(DslExporter)에
 * 보낸 파일을 덮어쓰고 deletedPaths 를 지워 "반영하면 이렇게 되는 DSL" 을 만든 뒤,
 * 콘솔 Deploy 가 저장소에서 읽은 DSL 에 하는 것과 같은 검사(DslValidator + DslImporter.check)와 변경 계산(DslImportPlanner)을 한다.
 * 경로는 저장소 최상위 기준 {applicationId}/... 이고, 이 애플리케이션 폴더 밖 경로는 받지 않는다.
 */
@Service
@RequiredArgsConstructor
public class DslCheckService {
    private final DslExporter dslExporter;
    private final DslValidator dslValidator;
    private final DslImporter dslImporter;
    private final McpProperties properties;

    public record Result(List<DslIssue> issues, List<DeployImportChange> changes) {
        public long errorCount() {
            return issues.stream().filter(DslIssue::isError).count();
        }

        public long warningCount() {
            return issues.size() - errorCount();
        }
    }

    /**
     * 반영하면 이렇게 되는 DSL: 이 애플리케이션의 지금 정의(DslExporter)에 보낸 파일을 덮어쓰고 deletedPaths 를 지운 것.
     *
     * @param localFiles     지금 정의. 애플리케이션 폴더 아래 경로 -> 파일
     * @param resultContents 반영 후 DSL. 애플리케이션 폴더 아래 경로 -> 내용
     */
    public record Overlay(Map<String, DslFile> localFiles, Map<String, String> resultContents) {
    }

    public Result check(String applicationId, JsonNode arguments) {
        return check(applicationId, overlay(applicationId, arguments, true));
    }

    /**
     * @param requireChanges true 면 files/deletedPaths 가 하나도 없을 때 거부한다 (검증, 미리보기). 시뮬레이션은 지금 정의만으로도 돌릴 수 있다
     */
    public Overlay overlay(String applicationId, JsonNode arguments, boolean requireChanges) {
        Map<String, String> files = readFiles(applicationId, arguments.path("files"));
        Set<String> deletedPaths = readDeletedPaths(applicationId, arguments.path("deletedPaths"));
        if(requireChanges && files.isEmpty() && deletedPaths.isEmpty()) {
            throw new McpToolException("files 또는 deletedPaths 를 넣어주세요. files 는 {\"" + applicationId + "/workflow/workflow/EMP_LIST.json\": \"파일 내용\"} 형식입니다.");
        }
        if(files.size() + deletedPaths.size() > properties.maxFiles()) {
            throw new McpToolException("한 번에 " + properties.maxFiles() + "개 파일까지 보낼 수 있습니다. 메타데이터 몇 개씩 나눠 검증하세요.");
        }

        String prefix = applicationId + "/";

        Map<String, DslFile> localFiles = new TreeMap<>();
        for(DslFile file : dslExporter.export(applicationId)) {
            localFiles.put(file.path().substring(prefix.length()), file);
        }

        Map<String, String> resultContents = new TreeMap<>();
        localFiles.forEach((path, file) -> resultContents.put(path, file.content()));
        files.forEach((path, content) -> resultContents.put(path.substring(prefix.length()), content));
        deletedPaths.forEach(path -> resultContents.remove(path.substring(prefix.length())));
        return new Overlay(localFiles, resultContents);
    }

    public Result check(String applicationId, Overlay overlay) {
        String prefix = applicationId + "/";
        Map<String, String> validateFiles = new LinkedHashMap<>();
        overlay.resultContents().forEach((path, content) -> validateFiles.put(prefix + path, content));

        List<DslIssue> issues = new ArrayList<>(dslValidator.validate(applicationId, validateFiles));
        DslImportPlanner.Plan plan = DslImportPlanner.plan(applicationId, overlay.localFiles(), overlay.resultContents(), false);
        issues.addAll(dslImporter.check(applicationId, plan.changes()));
        issues.sort(Comparator.comparing((DslIssue issue) -> issue.isError() ? 0 : 1)
                .thenComparing(issue -> issue.path() == null ? "" : issue.path()));
        return new Result(issues, plan.previewChanges());
    }

    private static Map<String, String> readFiles(String applicationId, JsonNode node) {
        Map<String, String> files = new TreeMap<>();
        if(node.isMissingNode() || node.isNull()) {
            return files;
        }
        if(!node.isObject()) {
            throw new McpToolException("files 는 {경로: 내용} 객체여야 합니다.");
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while(fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String path = normalize(field.getKey());
            requireOwnPath(applicationId, path);
            if(!field.getValue().isTextual()) {
                throw new McpToolException("'" + path + "' 의 내용은 문자열이어야 합니다 (JSON 파일도 문자열로 보냅니다).");
            }
            if(field.getValue().asText().contains(MetadataSupport.HIDDEN)) {
                throw new McpToolException("'" + path + "' 는 get_metadata 가 접속 정보를 가린 데이터소스 파일입니다. 데이터소스는 콘솔에서 관리하므로 보내지 마세요.");
            }
            files.put(path, field.getValue().asText());
        }
        return files;
    }

    private static Set<String> readDeletedPaths(String applicationId, JsonNode node) {
        Set<String> paths = new TreeSet<>();
        if(node.isMissingNode() || node.isNull()) {
            return paths;
        }
        if(!node.isArray()) {
            throw new McpToolException("deletedPaths 는 경로 배열이어야 합니다.");
        }
        for(JsonNode item : node) {
            String path = normalize(item.asText(""));
            requireOwnPath(applicationId, path);
            paths.add(path);
        }
        return paths;
    }

    private static String normalize(String path) {
        String value = path == null ? "" : path.trim().replace('\\', '/');
        while(value.startsWith("./")) value = value.substring(2);
        while(value.startsWith("/")) value = value.substring(1);
        return value;
    }

    // 이 애플리케이션 폴더 안의, DSL 로 다루는 파일만 받는다
    private static void requireOwnPath(String applicationId, String path) {
        if(path.isEmpty() || path.contains("..") || !path.startsWith(applicationId + "/")) {
            throw new McpToolException("'" + path + "' 는 이 애플리케이션 폴더(" + applicationId + "/) 아래 경로가 아닙니다. 경로는 저장소 최상위 기준 "
                    + applicationId + "/workflow/workflow/EMP_LIST.json 처럼 씁니다.");
        }
        if(!DslFolder.isDslFile(path) || DslFolder.locate(applicationId, path).isEmpty()) {
            throw new McpToolException("'" + path + "' 는 DSL 파일 위치가 아닙니다. 위치는 get_guide(topic=dsl-structure) 를 보세요.");
        }
    }
}
